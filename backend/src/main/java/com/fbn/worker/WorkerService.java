package com.fbn.worker;

import com.fbn.audit.AuditService;
import com.fbn.auth.AuthDtos;
import com.fbn.auth.AuthService;
import com.fbn.common.ApiException;
import com.fbn.common.Money;
import com.fbn.common.NumberGenerator;
import com.fbn.config.FbnProperties;
import com.fbn.notification.NotificationService;
import com.fbn.notification.NotificationType;
import com.fbn.security.AuthUser;
import com.fbn.security.CurrentUser;
import com.fbn.security.FieldEncryptor;
import com.fbn.user.*;
import com.fbn.worker.WorkerEntities.*;
import com.fbn.worker.WorkerRepositories.*;
import jakarta.validation.constraints.*;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.time.temporal.ChronoUnit;
import java.util.*;

@Service
public class WorkerService {
    private static final Set<String> SALARY_TYPES = Set.of("HOURLY", "DAILY", "MONTHLY", "PER_TRIP", "PER_EVENT", "COMMISSION");

    private final WorkerRepository workers;
    private final AttendanceRepository attendance;
    private final WorkAssignmentRepository work;
    private final LeaveRepository leaves;
    private final UserRepository users;
    private final AuthService auth;
    private final PasswordEncoder encoder;
    private final NumberGenerator numbers;
    private final FieldEncryptor encryptor;
    private final AuditService audit;
    private final NotificationService notifications;
    private final FbnProperties props;

    public WorkerService(WorkerRepository workers, AttendanceRepository attendance, WorkAssignmentRepository work, LeaveRepository leaves,
                         UserRepository users, AuthService auth, PasswordEncoder encoder, NumberGenerator numbers, FieldEncryptor encryptor,
                         AuditService audit, NotificationService notifications, FbnProperties props) {
        this.workers = workers;
        this.attendance = attendance;
        this.work = work;
        this.leaves = leaves;
        this.users = users;
        this.auth = auth;
        this.encoder = encoder;
        this.numbers = numbers;
        this.encryptor = encryptor;
        this.audit = audit;
        this.notifications = notifications;
        this.props = props;
    }

    public record WorkerRequest(UUID existingUserId, @Size(max = 150) String fullName, @Email String email,
                                @Pattern(regexp = "^[6-9]\\d{9}$", message = "Enter a valid 10-digit Indian mobile number") String phone,
                                @Pattern(regexp = AuthDtos.PASSWORD_RULE, message = AuthDtos.PASSWORD_MSG) String initialPassword,
                                UUID businessId, @Size(max = 100) String designation, @NotNull LocalDate joiningDate,
                                @NotBlank String employmentType, @NotBlank String salaryType,
                                @NotNull @DecimalMin("0") BigDecimal baseRate, @DecimalMin("0") @DecimalMax("100") BigDecimal commissionPercent,
                                @DecimalMin("1") BigDecimal overtimeMultiplier, @DecimalMin("1") @DecimalMax("24") BigDecimal standardDailyHours,
                                @Size(max = 30) String bankAccountNumber, String status) {}

    public record WorkerView(UUID id, UUID userId, String employeeCode, String name, String email, String phone, UUID businessId,
                             String designation, LocalDate joiningDate, String employmentType, String salaryType, BigDecimal baseRate,
                             BigDecimal commissionPercent, BigDecimal overtimeMultiplier, BigDecimal standardDailyHours,
                             String bankAccountMasked, String status, boolean alsoShareholder) {}

    public WorkerView view(Worker w, UserRoleRepository roles) {
        var u = users.findById(w.getUserId()).orElseThrow();
        String bank = w.getBankAccountEncrypted() == null ? null : FieldEncryptor.mask(encryptor.decrypt(w.getBankAccountEncrypted()));
        return new WorkerView(w.getId(), w.getUserId(), w.getEmployeeCode(), u.getFullName(), u.getEmail(), u.getPhone(), w.getBusinessId(),
                w.getDesignation(), w.getJoiningDate(), w.getEmploymentType(), w.getSalaryType(), w.getBaseRate(), w.getCommissionPercent(),
                w.getOvertimeMultiplier(), w.getStandardDailyHours(), bank, w.getStatus(),
                roles.existsByUserIdAndRole_RoleName(w.getUserId(), RoleName.SHAREHOLDER));
    }

    /** Onboards a worker: either links an existing account (e.g. a shareholder who also works) or creates one. */
    @Transactional
    public Worker onboard(WorkerRequest r) {
        AuthUser me = CurrentUser.get();
        if (!SALARY_TYPES.contains(r.salaryType())) throw ApiException.badRequest("Invalid salary type");
        if (!Set.of("FULL_TIME", "PART_TIME", "CONTRACT", "DAILY_WAGE").contains(r.employmentType())) throw ApiException.badRequest("Invalid employment type");
        if ("COMMISSION".equals(r.salaryType()) && r.commissionPercent() == null) throw ApiException.badRequest("Commission percent is required");
        User user;
        if (r.existingUserId() != null) {
            user = users.findById(r.existingUserId()).orElseThrow(() -> ApiException.notFound("User"));
        } else {
            if (r.fullName() == null || r.email() == null || r.initialPassword() == null) throw ApiException.badRequest("Name, email and initial password are required for a new worker account");
            if (users.findByEmailIgnoreCase(r.email()).isPresent()) throw ApiException.conflict("An account with this email already exists");
            if (r.phone() != null && users.existsByPhone(r.phone())) throw ApiException.conflict("An account with this phone number already exists");
            user = new User();
            user.setFullName(r.fullName().trim());
            user.setEmail(r.email().trim().toLowerCase());
            user.setPhone(r.phone());
            user.setPasswordHash(encoder.encode(r.initialPassword()));
            user.setStatus(UserStatus.ACTIVE);
            users.save(user);
        }
        if (workers.findByUserId(user.getId()).isPresent()) throw ApiException.conflict("This person is already registered as a worker");
        Worker w = new Worker();
        w.setUserId(user.getId());
        w.setEmployeeCode(numbers.next("EMP"));
        apply(w, r);
        workers.save(w);
        auth.grant(user.getId(), RoleName.WORKER, me.id());
        audit.log("WORKER_ONBOARDED", "Worker", w.getId(), Map.of("code", w.getEmployeeCode(), "salaryType", w.getSalaryType(), "rate", w.getBaseRate()));
        return w;
    }

    @Transactional
    public Worker update(UUID id, WorkerRequest r) {
        Worker w = get(id);
        Map<String, Object> before = Map.of("salaryType", w.getSalaryType(), "rate", w.getBaseRate(), "status", w.getStatus());
        apply(w, r);
        audit.log("WORKER_UPDATED", "Worker", id, before, Map.of("salaryType", w.getSalaryType(), "rate", w.getBaseRate(), "status", w.getStatus()));
        return w;
    }

    private void apply(Worker w, WorkerRequest r) {
        w.setBusinessId(r.businessId());
        w.setDesignation(r.designation());
        w.setJoiningDate(r.joiningDate());
        w.setEmploymentType(r.employmentType());
        w.setSalaryType(r.salaryType());
        w.setBaseRate(Money.round(r.baseRate()));
        w.setCommissionPercent(r.commissionPercent());
        if (r.overtimeMultiplier() != null) w.setOvertimeMultiplier(r.overtimeMultiplier());
        if (r.standardDailyHours() != null) w.setStandardDailyHours(r.standardDailyHours());
        if (r.bankAccountNumber() != null && !r.bankAccountNumber().isBlank()) w.setBankAccountEncrypted(encryptor.encrypt(r.bankAccountNumber().trim()));
        if (r.status() != null) w.setStatus(r.status());
    }

    public Worker get(UUID id) { return workers.findById(id).orElseThrow(() -> ApiException.notFound("Worker")); }

    public Worker me() {
        return workers.findByUserId(CurrentUser.get().id()).orElseThrow(() -> ApiException.forbidden("No worker profile is linked to this account"));
    }

    // ------------------------------------------------------------------ attendance
    @Transactional
    public Attendance checkIn() {
        Worker w = me();
        LocalDate today = LocalDate.now(props.zone());
        if (attendance.findByWorkerIdAndAttendanceDate(w.getId(), today).isPresent()) throw ApiException.conflict("You have already checked in today");
        Attendance a = new Attendance();
        a.setWorkerId(w.getId());
        a.setAttendanceDate(today);
        a.setCheckIn(Instant.now());
        a.setAttendanceStatus("PRESENT");
        return attendance.saveAndFlush(a);
    }

    @Transactional
    public Attendance checkOut() {
        Worker w = me();
        Attendance a = attendance.findByWorkerIdAndAttendanceDate(w.getId(), LocalDate.now(props.zone()))
                .orElseThrow(() -> ApiException.rule("Please check in first"));
        if (a.getCheckOut() != null) throw ApiException.conflict("You have already checked out today");
        a.setCheckOut(Instant.now());
        computeHours(a, w);
        return a;
    }

    private void computeHours(Attendance a, Worker w) {
        if (a.getCheckIn() == null || a.getCheckOut() == null) return;
        BigDecimal hours = BigDecimal.valueOf(Duration.between(a.getCheckIn(), a.getCheckOut()).toMinutes())
                .divide(BigDecimal.valueOf(60), 2, RoundingMode.HALF_UP).min(new BigDecimal("24"));
        a.setHoursWorked(hours);
        a.setOvertimeHours(hours.subtract(w.getStandardDailyHours()).max(BigDecimal.ZERO));
    }

    public record AttendanceRequest(@NotNull UUID workerId, @NotNull LocalDate date, Instant checkIn, Instant checkOut,
                                    @NotBlank String status, @Size(max = 1000) String notes) {}

    /** Supervisor-recorded attendance (verified at entry). */
    @Transactional
    public Attendance record(AttendanceRequest r) {
        AuthUser me = CurrentUser.get();
        Worker w = get(r.workerId());
        if (w.getUserId().equals(me.id())) throw ApiException.rule("You cannot record or verify your own attendance");
        if (!Set.of("PRESENT", "ABSENT", "HALF_DAY", "LEAVE", "HOLIDAY").contains(r.status())) throw ApiException.badRequest("Invalid status");
        if (attendance.findByWorkerIdAndAttendanceDate(w.getId(), r.date()).isPresent()) throw ApiException.conflict("Attendance for this worker and date already exists");
        Attendance a = new Attendance();
        a.setWorkerId(w.getId());
        a.setAttendanceDate(r.date());
        a.setCheckIn(r.checkIn());
        a.setCheckOut(r.checkOut());
        a.setAttendanceStatus(r.status());
        a.setNotes(r.notes());
        computeHours(a, w);
        a.setVerifiedBy(me.id());
        a.setVerifiedAt(Instant.now());
        attendance.saveAndFlush(a);
        audit.log("ATTENDANCE_RECORDED", "Worker", w.getId(), Map.of("date", r.date(), "status", r.status()));
        return a;
    }

    @Transactional
    public Attendance verifyAttendance(UUID attendanceId, BigDecimal overtimeHours) {
        AuthUser me = CurrentUser.get();
        Attendance a = attendance.findById(attendanceId).orElseThrow(() -> ApiException.notFound("Attendance"));
        Worker w = get(a.getWorkerId());
        if (w.getUserId().equals(me.id())) throw ApiException.rule("You cannot verify your own attendance");
        if (overtimeHours != null) a.setOvertimeHours(overtimeHours.max(BigDecimal.ZERO));
        a.setVerifiedBy(me.id());
        a.setVerifiedAt(Instant.now());
        audit.log("ATTENDANCE_VERIFIED", "Worker", w.getId(), Map.of("date", a.getAttendanceDate(), "overtime", a.getOvertimeHours()));
        return a;
    }

    // ------------------------------------------------------------------ work assignments
    public record SubmitWorkRequest(@DecimalMin("0") @DecimalMax("200") BigDecimal hoursWorked, @Min(0) Integer tripsCompleted,
                                    @Min(0) Integer eventsCompleted, @DecimalMin("0") BigDecimal revenueGenerated,
                                    @Size(max = 2000) String completionNotes, UUID proofDocumentId) {}

    public record ManualAssignmentRequest(@NotNull UUID workerId, @NotNull UUID businessId, @NotBlank @Size(max = 2000) String workDescription,
                                          @NotNull LocalDate workDate) {}

    @Transactional
    public WorkAssignment createAssignment(ManualAssignmentRequest r) {
        Worker w = get(r.workerId());
        WorkAssignment wa = new WorkAssignment();
        wa.setWorkerId(w.getId());
        wa.setBusinessId(r.businessId());
        wa.setWorkDescription(r.workDescription());
        wa.setWorkDate(r.workDate());
        wa.setAssignedBy(CurrentUser.get().id());
        work.save(wa);
        notifications.notify(w.getUserId(), NotificationType.WORKER_ASSIGNED, "New work assigned", r.workDescription() + " on " + r.workDate(), "/worker/assignments");
        audit.log("WORK_ASSIGNED", "WorkAssignment", wa.getId(), Map.of("worker", w.getEmployeeCode(), "date", r.workDate()));
        return wa;
    }

    @Transactional
    public WorkAssignment startWork(UUID id) {
        WorkAssignment wa = ownAssignment(id);
        if (!"ASSIGNED".equals(wa.getWorkStatus())) throw ApiException.rule("Work is already " + wa.getWorkStatus());
        wa.setWorkStatus("IN_PROGRESS");
        return wa;
    }

    @Transactional
    public WorkAssignment submitWork(UUID id, SubmitWorkRequest r) {
        WorkAssignment wa = ownAssignment(id);
        if (!Set.of("ASSIGNED", "IN_PROGRESS", "REJECTED").contains(wa.getWorkStatus())) throw ApiException.rule("Work cannot be submitted in status " + wa.getWorkStatus());
        if (r.hoursWorked() == null && r.tripsCompleted() == null && r.eventsCompleted() == null) {
            throw ApiException.badRequest("Enter hours worked, trips or events completed");
        }
        wa.setHoursWorked(r.hoursWorked());
        wa.setTripsCompleted(r.tripsCompleted());
        wa.setEventsCompleted(r.eventsCompleted());
        wa.setRevenueGenerated(r.revenueGenerated());
        wa.setCompletionNotes(r.completionNotes());
        wa.setProofDocumentId(r.proofDocumentId());
        wa.setSubmittedAt(Instant.now());
        wa.setWorkStatus("SUBMITTED");
        audit.log("WORK_SUBMITTED", "WorkAssignment", id, Map.of("hours", String.valueOf(r.hoursWorked()), "trips", String.valueOf(r.tripsCompleted())));
        notifications.notifyRoles(List.of(RoleName.ADMIN, RoleName.SUPER_ADMIN), NotificationType.WORK_COMPLETED,
                "Work submitted for verification", wa.getWorkDescription(), "/admin/work");
        return wa;
    }

    @Transactional
    public WorkAssignment verifyWork(UUID id, boolean approve, String reason) {
        AuthUser me = CurrentUser.get();
        WorkAssignment wa = work.findForUpdate(id).orElseThrow(() -> ApiException.notFound("Work assignment"));
        Worker w = get(wa.getWorkerId());
        if (w.getUserId().equals(me.id())) throw ApiException.rule("You cannot verify your own work");
        if (!"SUBMITTED".equals(wa.getWorkStatus())) throw ApiException.rule("Only submitted work can be verified");
        if (!approve && (reason == null || reason.isBlank())) throw ApiException.badRequest("Please give a reason");
        wa.setWorkStatus(approve ? "VERIFIED" : "REJECTED");
        wa.setVerifiedBy(me.id());
        wa.setVerifiedAt(Instant.now());
        wa.setRejectionReason(approve ? null : reason);
        audit.log(approve ? "WORK_VERIFIED" : "WORK_REJECTED", "WorkAssignment", id, Map.of("reason", String.valueOf(reason)));
        notifications.notify(w.getUserId(), NotificationType.WORK_VERIFIED, approve ? "Work verified" : "Work needs correction",
                approve ? wa.getWorkDescription() : reason, "/worker/assignments");
        return wa;
    }

    private WorkAssignment ownAssignment(UUID id) {
        Worker w = me();
        WorkAssignment wa = work.findForUpdate(id).orElseThrow(() -> ApiException.notFound("Work assignment"));
        if (!wa.getWorkerId().equals(w.getId())) throw ApiException.forbidden("This work is assigned to someone else");
        return wa;
    }

    // ------------------------------------------------------------------ leave
    public record LeaveRequest(@NotBlank String leaveType, @NotNull LocalDate startDate, @NotNull LocalDate endDate, @Size(max = 1000) String reason) {}

    @Transactional
    public EmployeeLeave requestLeave(LeaveRequest r) {
        Worker w = me();
        if (r.endDate().isBefore(r.startDate())) throw ApiException.badRequest("End date cannot be before start date");
        if (!Set.of("CASUAL", "SICK", "EARNED", "UNPAID", "OTHER").contains(r.leaveType())) throw ApiException.badRequest("Invalid leave type");
        if (ChronoUnit.DAYS.between(r.startDate(), r.endDate()) > 60) throw ApiException.badRequest("Leave cannot exceed 60 days per request");
        if (leaves.overlaps(w.getId(), r.startDate(), r.endDate())) throw ApiException.conflict("You already have leave for these dates");
        EmployeeLeave l = new EmployeeLeave();
        l.setWorkerId(w.getId());
        l.setLeaveType(r.leaveType());
        l.setStartDate(r.startDate());
        l.setEndDate(r.endDate());
        l.setReason(r.reason());
        leaves.save(l);
        notifications.notifyRoles(List.of(RoleName.ADMIN), NotificationType.LEAVE_UPDATE, "Leave request", w.getEmployeeCode() + ": " + r.startDate() + " to " + r.endDate(), "/admin/workers");
        return l;
    }

    @Transactional
    public EmployeeLeave decideLeave(UUID id, boolean approve) {
        AuthUser me = CurrentUser.get();
        EmployeeLeave l = leaves.findById(id).orElseThrow(() -> ApiException.notFound("Leave"));
        Worker w = get(l.getWorkerId());
        if (w.getUserId().equals(me.id())) throw ApiException.rule("You cannot approve your own leave");
        if (!"PENDING".equals(l.getStatus())) throw ApiException.rule("Leave already " + l.getStatus());
        l.setStatus(approve ? "APPROVED" : "REJECTED");
        l.setDecidedBy(me.id());
        l.setDecidedAt(Instant.now());
        audit.log("LEAVE_" + l.getStatus(), "Worker", w.getId(), Map.of("from", l.getStartDate(), "to", l.getEndDate()));
        notifications.notify(w.getUserId(), NotificationType.LEAVE_UPDATE, "Leave " + l.getStatus().toLowerCase(), l.getStartDate() + " to " + l.getEndDate(), "/worker/attendance");
        return l;
    }
}
