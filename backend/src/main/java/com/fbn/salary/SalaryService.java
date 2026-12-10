package com.fbn.salary;

import com.fbn.audit.AuditService;
import com.fbn.common.ApiException;
import com.fbn.common.Money;
import com.fbn.config.FbnProperties;
import com.fbn.finance.Accounts;
import com.fbn.finance.LedgerService;
import com.fbn.finance.LedgerService.Line;
import com.fbn.notification.NotificationService;
import com.fbn.notification.NotificationType;
import com.fbn.security.AuthUser;
import com.fbn.security.CurrentUser;
import com.fbn.user.RoleName;
import com.fbn.worker.WorkerEntities.*;
import com.fbn.worker.WorkerRepositories.*;
import jakarta.validation.Valid;
import jakarta.validation.constraints.*;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.Instant;
import java.time.LocalDate;
import java.time.temporal.ChronoUnit;
import java.util.*;

/**
 * Salary calculation rules (configurable per worker):
 *  HOURLY      base rate × verified work hours                                 (e.g. 5 h × ₹300 = ₹1,500)
 *  DAILY       base rate × verified present days (half-day = 0.5) + overtime
 *  MONTHLY     base rate × payable days / days in month (unpaid absence deducted) + overtime
 *  PER_TRIP    base rate × verified trips
 *  PER_EVENT   base rate × verified events
 *  COMMISSION  commission % × verified revenue generated
 * Overtime pay = overtime hours × (hourly equivalent) × overtime multiplier.
 *
 * Salary is an operating expense of the company. It is completely independent of shareholding: nothing here
 * reads or writes the share register.
 */
@Service
public class SalaryService {
    private final SalaryRepository salaries;
    private final SalaryComponentRepository components;
    private final WorkerRepository workers;
    private final AttendanceRepository attendance;
    private final WorkAssignmentRepository work;
    private final LeaveRepository leaves;
    private final LedgerService ledger;
    private final AuditService audit;
    private final NotificationService notifications;
    private final FbnProperties props;

    public SalaryService(SalaryRepository salaries, SalaryComponentRepository components, WorkerRepository workers, AttendanceRepository attendance,
                         WorkAssignmentRepository work, LeaveRepository leaves, LedgerService ledger, AuditService audit,
                         NotificationService notifications, FbnProperties props) {
        this.salaries = salaries;
        this.components = components;
        this.workers = workers;
        this.attendance = attendance;
        this.work = work;
        this.leaves = leaves;
        this.ledger = ledger;
        this.audit = audit;
        this.notifications = notifications;
        this.props = props;
    }

    public record Adjustment(@NotBlank @Size(max = 100) String name, @NotNull @DecimalMin("0") BigDecimal amount) {}

    public record CalculateRequest(@NotNull UUID workerId, @NotNull LocalDate periodStart, @NotNull LocalDate periodEnd,
                                   List<@Valid Adjustment> bonuses, List<@Valid Adjustment> deductions) {}

    public record Calculation(BigDecimal units, BigDecimal basic, BigDecimal overtime, List<Adjustment> earnings, List<Adjustment> deductions, String explanation) {}

    /** Pure calculation (no persistence) — used for previews, worker earnings view and tests. */
    @Transactional(readOnly = true)
    public Calculation compute(Worker w, LocalDate from, LocalDate to) {
        BigDecimal rate = w.getBaseRate();
        BigDecimal hourlyEquivalent;
        BigDecimal units, basic, overtimeHours = BigDecimal.ZERO;
        List<Adjustment> deductions = new ArrayList<>();
        String explanation;
        List<Attendance> att = attendance.findByWorkerIdAndAttendanceDateBetweenOrderByAttendanceDate(w.getId(), from, to).stream()
                .filter(a -> a.getVerifiedBy() != null).toList();
        List<WorkAssignment> verified = work.findByWorkerIdAndWorkStatusAndWorkDateBetween(w.getId(), "VERIFIED", from, to);
        switch (w.getSalaryType()) {
            case "HOURLY" -> {
                units = verified.stream().map(x -> Money.nz(x.getHoursWorked())).reduce(BigDecimal.ZERO, BigDecimal::add);
                basic = Money.round(rate.multiply(units));
                hourlyEquivalent = rate;
                explanation = units.stripTrailingZeros().toPlainString() + " verified hours × ₹" + rate;
            }
            case "DAILY" -> {
                units = att.stream().map(a -> switch (a.getAttendanceStatus()) {
                    case "PRESENT" -> BigDecimal.ONE;
                    case "HALF_DAY" -> new BigDecimal("0.5");
                    default -> BigDecimal.ZERO;
                }).reduce(BigDecimal.ZERO, BigDecimal::add);
                basic = Money.round(rate.multiply(units));
                hourlyEquivalent = rate.divide(w.getStandardDailyHours(), 4, RoundingMode.HALF_UP);
                overtimeHours = att.stream().map(a -> Money.nz(a.getOvertimeHours())).reduce(BigDecimal.ZERO, BigDecimal::add);
                explanation = units.stripTrailingZeros().toPlainString() + " verified days × ₹" + rate;
            }
            case "MONTHLY" -> {
                int daysInMonth = from.lengthOfMonth();
                long periodDays = ChronoUnit.DAYS.between(from, to) + 1;
                BigDecimal perDay = rate.divide(BigDecimal.valueOf(daysInMonth), 4, RoundingMode.HALF_UP);
                long absent = att.stream().filter(a -> "ABSENT".equals(a.getAttendanceStatus())).count();
                long unpaidLeave = leaves.approvedIn(w.getId(), from, to).stream().filter(l -> "UNPAID".equals(l.getLeaveType()))
                        .mapToLong(l -> ChronoUnit.DAYS.between(l.getStartDate().isBefore(from) ? from : l.getStartDate(),
                                l.getEndDate().isAfter(to) ? to : l.getEndDate()) + 1).sum();
                units = BigDecimal.valueOf(periodDays);
                basic = Money.round(perDay.multiply(BigDecimal.valueOf(Math.min(periodDays, daysInMonth))));
                if (absent + unpaidLeave > 0) deductions.add(new Adjustment("Unpaid absence (" + (absent + unpaidLeave) + " days)",
                        Money.round(perDay.multiply(BigDecimal.valueOf(absent + unpaidLeave))).min(basic)));
                hourlyEquivalent = perDay.divide(w.getStandardDailyHours(), 4, RoundingMode.HALF_UP);
                overtimeHours = att.stream().map(a -> Money.nz(a.getOvertimeHours())).reduce(BigDecimal.ZERO, BigDecimal::add);
                explanation = "Monthly ₹" + rate + " for " + periodDays + " of " + daysInMonth + " days";
            }
            case "PER_TRIP" -> {
                units = BigDecimal.valueOf(verified.stream().mapToInt(x -> x.getTripsCompleted() == null ? 0 : x.getTripsCompleted()).sum());
                basic = Money.round(rate.multiply(units));
                hourlyEquivalent = BigDecimal.ZERO;
                explanation = units.toPlainString() + " verified trips × ₹" + rate;
            }
            case "PER_EVENT" -> {
                units = BigDecimal.valueOf(verified.stream().mapToInt(x -> x.getEventsCompleted() == null ? 0 : x.getEventsCompleted()).sum());
                basic = Money.round(rate.multiply(units));
                hourlyEquivalent = BigDecimal.ZERO;
                explanation = units.toPlainString() + " verified events × ₹" + rate;
            }
            case "COMMISSION" -> {
                units = verified.stream().map(x -> Money.nz(x.getRevenueGenerated())).reduce(BigDecimal.ZERO, BigDecimal::add);
                basic = Money.percentOf(units, w.getCommissionPercent());
                hourlyEquivalent = BigDecimal.ZERO;
                explanation = w.getCommissionPercent() + "% of ₹" + units + " verified revenue";
            }
            default -> throw new IllegalStateException("Unknown salary type");
        }
        BigDecimal overtime = Money.round(overtimeHours.multiply(hourlyEquivalent).multiply(w.getOvertimeMultiplier()));
        return new Calculation(units, basic, overtime, List.of(), deductions, explanation
                + (overtime.signum() > 0 ? "; overtime " + overtimeHours.stripTrailingZeros().toPlainString() + " h × " + w.getOvertimeMultiplier() + "x" : ""));
    }

    @Transactional
    public SalaryRecord calculate(CalculateRequest r) {
        AuthUser me = CurrentUser.get();
        if (r.periodEnd().isBefore(r.periodStart())) throw ApiException.badRequest("Period end cannot be before start");
        Worker w = workers.findById(r.workerId()).orElseThrow(() -> ApiException.notFound("Worker"));
        if (w.getUserId().equals(me.id())) throw ApiException.rule("You cannot prepare your own salary record");
        Calculation c = compute(w, r.periodStart(), r.periodEnd());
        List<Adjustment> bonuses = r.bonuses() == null ? List.of() : r.bonuses();
        List<Adjustment> deds = new ArrayList<>(c.deductions());
        if (r.deductions() != null) deds.addAll(r.deductions());
        BigDecimal bonus = bonuses.stream().map(a -> Money.round(a.amount())).reduce(Money.ZERO, BigDecimal::add);
        BigDecimal deduction = deds.stream().map(a -> Money.round(a.amount())).reduce(Money.ZERO, BigDecimal::add);
        BigDecimal gross = c.basic().add(c.overtime()).add(bonus);
        if (deduction.compareTo(gross) > 0) throw ApiException.rule("Deductions cannot exceed gross pay (₹" + gross + ")");

        SalaryRecord s = new SalaryRecord();
        s.setWorkerId(w.getId());
        s.setPeriodStart(r.periodStart());
        s.setPeriodEnd(r.periodEnd());
        s.setSalaryType(w.getSalaryType());
        s.setUnits(c.units());
        s.setBasicAmount(c.basic());
        s.setOvertimeAmount(c.overtime());
        s.setBonus(bonus);
        s.setDeduction(deduction);
        s.setTotalSalary(gross.subtract(deduction));
        s.setCreatedBy(me.id());
        salaries.saveAndFlush(s); // unique index rejects a second live record for the same worker & period
        addComponent(s, "EARNING", "Basic: " + c.explanation(), c.basic());
        if (c.overtime().signum() > 0) addComponent(s, "EARNING", "Overtime", c.overtime());
        bonuses.forEach(b -> addComponent(s, "EARNING", "Bonus: " + b.name(), Money.round(b.amount())));
        deds.forEach(d -> addComponent(s, "DEDUCTION", d.name(), Money.round(d.amount())));
        audit.log("SALARY_CALCULATED", "SalaryRecord", s.getId(), Map.of("worker", w.getEmployeeCode(), "period", r.periodStart() + ".." + r.periodEnd(),
                "total", s.getTotalSalary()));
        return s;
    }

    private void addComponent(SalaryRecord s, String type, String name, BigDecimal amount) {
        SalaryComponent c = new SalaryComponent();
        c.setSalaryRecordId(s.getId());
        c.setComponentType(type);
        c.setName(name.length() > 100 ? name.substring(0, 100) : name);
        c.setAmount(amount);
        components.save(c);
    }

    @Transactional
    public SalaryRecord approve(UUID id) {
        AuthUser me = CurrentUser.get();
        SalaryRecord s = salaries.findForUpdate(id).orElseThrow(() -> ApiException.notFound("Salary record"));
        Worker w = workers.findById(s.getWorkerId()).orElseThrow();
        if (w.getUserId().equals(me.id())) throw ApiException.rule("Workers cannot approve their own salary");
        if (s.getCreatedBy().equals(me.id()) && !me.has(RoleName.SUPER_ADMIN)) throw ApiException.rule("Salary must be approved by someone other than the preparer");
        if (!"DRAFT".equals(s.getPaymentStatus())) throw ApiException.rule("Only draft salary records can be approved");
        s.setPaymentStatus("APPROVED");
        s.setApprovedBy(me.id());
        s.setApprovedAt(Instant.now());
        audit.log("SALARY_APPROVED", "SalaryRecord", id, Map.of("total", s.getTotalSalary()));
        notifications.notify(w.getUserId(), NotificationType.SALARY_APPROVED, "Salary approved",
                "₹" + s.getTotalSalary() + " for " + s.getPeriodStart() + " to " + s.getPeriodEnd(), "/worker/salary");
        return s;
    }

    @Transactional
    public SalaryRecord cancel(UUID id) {
        SalaryRecord s = salaries.findForUpdate(id).orElseThrow(() -> ApiException.notFound("Salary record"));
        if ("PAID".equals(s.getPaymentStatus())) throw ApiException.rule("Paid salary cannot be cancelled; use a journal correction");
        s.setPaymentStatus("CANCELLED");
        audit.log("SALARY_CANCELLED", "SalaryRecord", id, null);
        return s;
    }

    public record PayRequest(@NotBlank String paymentMethod, @Size(max = 100) String reference) {}

    /** Pays an approved salary once (row lock + status + DB check) and books it as an operating expense. */
    @Transactional
    public SalaryRecord pay(UUID id, PayRequest r) {
        AuthUser me = CurrentUser.get();
        SalaryRecord s = salaries.findForUpdate(id).orElseThrow(() -> ApiException.notFound("Salary record"));
        Worker w = workers.findById(s.getWorkerId()).orElseThrow();
        if (w.getUserId().equals(me.id())) throw ApiException.rule("You cannot pay your own salary");
        if ("PAID".equals(s.getPaymentStatus())) throw ApiException.conflict("This salary has already been paid");
        if (!"APPROVED".equals(s.getPaymentStatus())) throw ApiException.rule("Salary must be approved before payment");
        if (!Set.of("CASH", "UPI", "BANK_TRANSFER", "CHEQUE").contains(r.paymentMethod())) throw ApiException.badRequest("Invalid payment method");
        if (s.getTotalSalary().signum() == 0) throw ApiException.rule("Nothing to pay");
        var money = ledger.moneyAccountFor(r.paymentMethod());
        String desc = "Salary " + w.getEmployeeCode() + " " + s.getPeriodStart() + " to " + s.getPeriodEnd();
        var posted = ledger.post(new LedgerService.TxSpec("SALARY", "OUT", s.getTotalSalary(), r.paymentMethod(), money.financialAccountId(),
                        w.getBusinessId(), r.reference(), "SALARY", desc, null, null, Instant.now()),
                desc, LocalDate.now(props.zone()), "SalaryRecord", s.getId(),
                List.of(Line.dr(Accounts.SALARIES, s.getTotalSalary(), w.getBusinessId(), desc),
                        Line.cr(money.ledgerCode(), s.getTotalSalary(), w.getBusinessId(), desc)));
        s.setTransactionId(posted.transactionId());
        s.setPaymentReference(r.reference());
        s.setPaidAt(Instant.now());
        s.setSalaryDate(LocalDate.now(props.zone()));
        s.setPaymentStatus("PAID");
        audit.log("SALARY_PAID", "SalaryRecord", id, Map.of("transaction", posted.transactionNumber(), "amount", s.getTotalSalary()));
        notifications.notify(w.getUserId(), NotificationType.SALARY_PAID, "Salary paid", "₹" + s.getTotalSalary() + " via " + r.paymentMethod(), "/worker/salary");
        return s;
    }
}
