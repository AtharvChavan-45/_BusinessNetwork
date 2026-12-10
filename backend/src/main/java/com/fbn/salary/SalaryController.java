package com.fbn.salary;

import com.fbn.common.ApiException;
import com.fbn.security.AuthUser;
import com.fbn.security.CurrentUser;
import com.fbn.user.UserRepository;
import com.fbn.worker.WorkerEntities.*;
import com.fbn.worker.WorkerRepositories.*;
import jakarta.validation.Valid;
import org.springframework.http.HttpStatus;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.*;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.UUID;

@RestController
@RequestMapping("/api/salaries")
public class SalaryController {
    private final SalaryService service;
    private final SalaryRepository salaries;
    private final SalaryComponentRepository components;
    private final WorkerRepository workers;
    private final UserRepository users;

    public SalaryController(SalaryService service, SalaryRepository salaries, SalaryComponentRepository components, WorkerRepository workers,
                            UserRepository users) {
        this.service = service;
        this.salaries = salaries;
        this.components = components;
        this.workers = workers;
        this.users = users;
    }

    public record SalaryView(UUID id, UUID workerId, String workerName, String employeeCode, LocalDate periodStart, LocalDate periodEnd,
                             String salaryType, BigDecimal units, BigDecimal basicAmount, BigDecimal overtimeAmount, BigDecimal bonus,
                             BigDecimal deduction, BigDecimal totalSalary, String paymentStatus, Instant approvedAt, Instant paidAt,
                             String paymentReference, UUID transactionId, List<SalaryComponent> components) {}

    private SalaryView view(SalaryRecord s) {
        Worker w = workers.findById(s.getWorkerId()).orElseThrow();
        String name = users.findById(w.getUserId()).map(u -> u.getFullName()).orElse("—");
        return new SalaryView(s.getId(), w.getId(), name, w.getEmployeeCode(), s.getPeriodStart(), s.getPeriodEnd(), s.getSalaryType(),
                s.getUnits(), s.getBasicAmount(), s.getOvertimeAmount(), s.getBonus(), s.getDeduction(), s.getTotalSalary(),
                s.getPaymentStatus(), s.getApprovedAt(), s.getPaidAt(), s.getPaymentReference(), s.getTransactionId(),
                components.findBySalaryRecordId(s.getId()));
    }

    @GetMapping
    @PreAuthorize("hasAnyRole('ADMIN','SUPER_ADMIN','ACCOUNTANT')")
    public List<SalaryView> list(@RequestParam(required = false) UUID workerId) {
        var list = workerId == null ? salaries.findAllByOrderByPeriodStartDescCreatedAtDesc() : salaries.findByWorkerIdOrderByPeriodStartDesc(workerId);
        return list.stream().map(this::view).toList();
    }

    @GetMapping("/me")
    @PreAuthorize("hasRole('WORKER')")
    public List<SalaryView> mine() {
        AuthUser me = CurrentUser.get();
        Worker w = workers.findByUserId(me.id()).orElseThrow(() -> ApiException.forbidden("No worker profile"));
        return salaries.findByWorkerIdOrderByPeriodStartDesc(w.getId()).stream().map(this::view).toList();
    }

    @GetMapping("/preview")
    @PreAuthorize("hasAnyRole('ADMIN','SUPER_ADMIN','ACCOUNTANT')")
    public SalaryService.Calculation preview(@RequestParam UUID workerId, @RequestParam LocalDate from, @RequestParam LocalDate to) {
        return service.compute(workers.findById(workerId).orElseThrow(() -> ApiException.notFound("Worker")), from, to);
    }

    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    @PreAuthorize("hasAnyRole('ADMIN','SUPER_ADMIN','ACCOUNTANT')")
    public SalaryView calculate(@Valid @RequestBody SalaryService.CalculateRequest r) { return view(service.calculate(r)); }

    @PostMapping("/{id}/approve")
    @PreAuthorize("hasAnyRole('ADMIN','SUPER_ADMIN','ACCOUNTANT')")
    public SalaryView approve(@PathVariable UUID id) { return view(service.approve(id)); }

    @PostMapping("/{id}/pay")
    @PreAuthorize("hasAnyRole('ADMIN','SUPER_ADMIN','ACCOUNTANT')")
    public SalaryView pay(@PathVariable UUID id, @Valid @RequestBody SalaryService.PayRequest r) { return view(service.pay(id, r)); }

    @PostMapping("/{id}/cancel")
    @PreAuthorize("hasAnyRole('ADMIN','SUPER_ADMIN','ACCOUNTANT')")
    public SalaryView cancel(@PathVariable UUID id) { return view(service.cancel(id)); }
}
