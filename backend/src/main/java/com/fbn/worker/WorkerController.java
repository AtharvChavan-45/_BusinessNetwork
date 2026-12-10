package com.fbn.worker;

import com.fbn.common.ApiException;
import com.fbn.config.FbnProperties;
import com.fbn.salary.SalaryService;
import com.fbn.security.AuthUser;
import com.fbn.security.CurrentUser;
import com.fbn.user.UserRepository;
import com.fbn.user.UserRoleRepository;
import com.fbn.worker.WorkerEntities.*;
import com.fbn.worker.WorkerRepositories.*;
import jakarta.validation.Valid;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.http.HttpStatus;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.*;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.*;

@RestController
@RequestMapping("/api")
public class WorkerController {
    private final WorkerService service;
    private final SalaryService salary;
    private final WorkerRepository workers;
    private final AttendanceRepository attendance;
    private final WorkAssignmentRepository work;
    private final LeaveRepository leaves;
    private final UserRoleRepository roles;
    private final UserRepository users;
    private final FbnProperties props;

    public WorkerController(WorkerService service, SalaryService salary, WorkerRepository workers, AttendanceRepository attendance,
                            WorkAssignmentRepository work, LeaveRepository leaves, UserRoleRepository roles, UserRepository users, FbnProperties props) {
        this.service = service;
        this.salary = salary;
        this.workers = workers;
        this.attendance = attendance;
        this.work = work;
        this.leaves = leaves;
        this.roles = roles;
        this.users = users;
        this.props = props;
    }

    public record AssignmentView(UUID id, UUID workerId, String workerName, UUID businessId, UUID bookingId, String workDescription,
                                 LocalDate workDate, java.time.Instant scheduledStart, java.time.Instant scheduledEnd, BigDecimal hoursWorked,
                                 Integer tripsCompleted, Integer eventsCompleted, BigDecimal revenueGenerated, String workStatus,
                                 String completionNotes, UUID proofDocumentId, String rejectionReason, java.time.Instant submittedAt,
                                 java.time.Instant verifiedAt) {}

    private AssignmentView view(WorkAssignment w) {
        String name = workers.findById(w.getWorkerId()).flatMap(x -> users.findById(x.getUserId())).map(u -> u.getFullName()).orElse("—");
        return new AssignmentView(w.getId(), w.getWorkerId(), name, w.getBusinessId(), w.getBookingId(), w.getWorkDescription(), w.getWorkDate(),
                w.getScheduledStart(), w.getScheduledEnd(), w.getHoursWorked(), w.getTripsCompleted(), w.getEventsCompleted(),
                w.getRevenueGenerated(), w.getWorkStatus(), w.getCompletionNotes(), w.getProofDocumentId(), w.getRejectionReason(),
                w.getSubmittedAt(), w.getVerifiedAt());
    }

    // ---------------------------------------------------------------- admin: workers
    @GetMapping("/workers")
    @PreAuthorize("hasAnyRole('ADMIN','SUPER_ADMIN','ACCOUNTANT')")
    public List<WorkerService.WorkerView> list() {
        return workers.findAllByOrderByEmployeeCode().stream().map(w -> service.view(w, roles)).toList();
    }

    @GetMapping("/workers/{id}")
    @PreAuthorize("hasAnyRole('ADMIN','SUPER_ADMIN','ACCOUNTANT')")
    public WorkerService.WorkerView get(@PathVariable UUID id) { return service.view(service.get(id), roles); }

    @PostMapping("/workers")
    @ResponseStatus(HttpStatus.CREATED)
    @PreAuthorize("hasAnyRole('ADMIN','SUPER_ADMIN')")
    public WorkerService.WorkerView onboard(@Valid @RequestBody WorkerService.WorkerRequest r) { return service.view(service.onboard(r), roles); }

    @PutMapping("/workers/{id}")
    @PreAuthorize("hasAnyRole('ADMIN','SUPER_ADMIN')")
    public WorkerService.WorkerView update(@PathVariable UUID id, @Valid @RequestBody WorkerService.WorkerRequest r) {
        return service.view(service.update(id, r), roles);
    }

    // ---------------------------------------------------------------- worker self-service
    @GetMapping("/workers/me")
    @PreAuthorize("hasRole('WORKER')")
    public WorkerService.WorkerView me() { return service.view(service.me(), roles); }

    @GetMapping("/workers/me/assignments")
    @PreAuthorize("hasRole('WORKER')")
    public List<AssignmentView> myAssignments() {
        return work.findByWorkerIdOrderByWorkDateDesc(service.me().getId()).stream().map(this::view).toList();
    }

    @PostMapping("/work-assignments/{id}/start")
    @PreAuthorize("hasRole('WORKER')")
    public AssignmentView startWork(@PathVariable UUID id) { return view(service.startWork(id)); }

    @PostMapping("/work-assignments/{id}/submit")
    @PreAuthorize("hasRole('WORKER')")
    public AssignmentView submit(@PathVariable UUID id, @Valid @RequestBody WorkerService.SubmitWorkRequest r) { return view(service.submitWork(id, r)); }

    @GetMapping("/workers/me/attendance")
    @PreAuthorize("hasRole('WORKER')")
    public List<Attendance> myAttendance(@RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate from,
                                         @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate to) {
        LocalDate t = to == null ? LocalDate.now(props.zone()) : to;
        LocalDate f = from == null ? t.withDayOfMonth(1) : from;
        return attendance.findByWorkerIdAndAttendanceDateBetweenOrderByAttendanceDate(service.me().getId(), f, t);
    }

    @PostMapping("/workers/me/check-in")
    @PreAuthorize("hasRole('WORKER')")
    public Attendance checkIn() { return service.checkIn(); }

    @PostMapping("/workers/me/check-out")
    @PreAuthorize("hasRole('WORKER')")
    public Attendance checkOut() { return service.checkOut(); }

    @GetMapping("/workers/me/leaves")
    @PreAuthorize("hasRole('WORKER')")
    public List<EmployeeLeave> myLeaves() { return leaves.findByWorkerIdOrderByStartDateDesc(service.me().getId()); }

    @PostMapping("/workers/me/leaves")
    @PreAuthorize("hasRole('WORKER')")
    public EmployeeLeave requestLeave(@Valid @RequestBody WorkerService.LeaveRequest r) { return service.requestLeave(r); }

    /** Estimated earnings from verified work/attendance (before approval). */
    @GetMapping("/workers/me/earnings")
    @PreAuthorize("hasRole('WORKER')")
    public Map<String, Object> myEarnings(@RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate from,
                                          @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate to) {
        Worker w = service.me();
        LocalDate t = to == null ? LocalDate.now(props.zone()) : to;
        LocalDate f = from == null ? t.withDayOfMonth(1) : from;
        List<Map<String, Object>> daily = new ArrayList<>();
        for (LocalDate d = f; !d.isAfter(t); d = d.plusDays(1)) {
            var c = salary.compute(w, d, d);
            BigDecimal amt = "MONTHLY".equals(w.getSalaryType()) ? c.overtime() : c.basic().add(c.overtime());
            if (amt.signum() > 0) daily.add(Map.of("date", d, "amount", amt, "explanation", c.explanation()));
        }
        var period = salary.compute(w, f, t);
        return Map.of("from", f, "to", t, "salaryType", w.getSalaryType(), "estimatedTotal", period.basic().add(period.overtime()),
                "explanation", period.explanation(), "daily", daily);
    }

    // ---------------------------------------------------------------- admin: attendance / work / leave
    @GetMapping("/attendance")
    @PreAuthorize("hasAnyRole('ADMIN','SUPER_ADMIN','ACCOUNTANT')")
    public List<Attendance> attendance(@RequestParam(required = false) UUID workerId,
                                       @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate from,
                                       @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate to) {
        LocalDate t = to == null ? LocalDate.now(props.zone()) : to;
        LocalDate f = from == null ? t.minusDays(30) : from;
        return workerId == null ? attendance.findByAttendanceDateBetweenOrderByAttendanceDateDesc(f, t)
                : attendance.findByWorkerIdAndAttendanceDateBetweenOrderByAttendanceDate(workerId, f, t);
    }

    @PostMapping("/attendance")
    @PreAuthorize("hasAnyRole('ADMIN','SUPER_ADMIN')")
    public Attendance recordAttendance(@Valid @RequestBody WorkerService.AttendanceRequest r) { return service.record(r); }

    @PostMapping("/attendance/{id}/verify")
    @PreAuthorize("hasAnyRole('ADMIN','SUPER_ADMIN')")
    public Attendance verifyAttendance(@PathVariable UUID id, @RequestBody(required = false) Map<String, BigDecimal> body) {
        return service.verifyAttendance(id, body == null ? null : body.get("overtimeHours"));
    }

    @GetMapping("/work-assignments")
    @PreAuthorize("hasAnyRole('ADMIN','SUPER_ADMIN','ACCOUNTANT')")
    public List<AssignmentView> assignments(@RequestParam(required = false) String status) {
        var list = status == null ? work.findAllByOrderByWorkDateDesc() : work.findByWorkStatusOrderByWorkDateDesc(status);
        return list.stream().map(this::view).toList();
    }

    @PostMapping("/work-assignments")
    @PreAuthorize("hasAnyRole('ADMIN','SUPER_ADMIN')")
    public AssignmentView createAssignment(@Valid @RequestBody WorkerService.ManualAssignmentRequest r) { return view(service.createAssignment(r)); }

    public record VerifyRequest(boolean approve, String reason) {}

    @PostMapping("/work-assignments/{id}/verify")
    @PreAuthorize("hasAnyRole('ADMIN','SUPER_ADMIN')")
    public AssignmentView verify(@PathVariable UUID id, @RequestBody VerifyRequest r) { return view(service.verifyWork(id, r.approve(), r.reason())); }

    @GetMapping("/leaves")
    @PreAuthorize("hasAnyRole('ADMIN','SUPER_ADMIN')")
    public List<EmployeeLeave> leaves() { return leaves.findAllByOrderByCreatedAtDesc(); }

    @PostMapping("/leaves/{id}/decide")
    @PreAuthorize("hasAnyRole('ADMIN','SUPER_ADMIN')")
    public EmployeeLeave decideLeave(@PathVariable UUID id, @RequestBody VerifyRequest r) { return service.decideLeave(id, r.approve()); }
}
