package com.fbn.worker;

import com.fbn.common.BaseEntity;
import jakarta.persistence.Entity;
import jakarta.persistence.Table;
import jakarta.persistence.Version;
import lombok.Getter;
import lombok.Setter;
import org.hibernate.annotations.CreationTimestamp;
import org.hibernate.annotations.UpdateTimestamp;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.util.UUID;

public final class WorkerEntities {
    private WorkerEntities() {}

    @Entity(name = "Worker")
    @Table(name = "workers")
    @Getter
    @Setter
    public static class Worker extends BaseEntity {
        private UUID userId;
        private String employeeCode;
        private UUID businessId;
        private String designation;
        private LocalDate joiningDate;
        private String employmentType;
        private String salaryType;
        private BigDecimal baseRate;
        private BigDecimal commissionPercent;
        private BigDecimal overtimeMultiplier = new BigDecimal("1.50");
        private BigDecimal standardDailyHours = new BigDecimal("8");
        private String bankAccountEncrypted;
        private String status = "ACTIVE";
        @Version
        private long version;
        @CreationTimestamp
        @jakarta.persistence.Column(updatable = false)
        private Instant createdAt;
        @UpdateTimestamp
        private Instant updatedAt;
    }

    @Entity(name = "Attendance")
    @Table(name = "worker_attendance")
    @Getter
    @Setter
    public static class Attendance extends BaseEntity {
        private UUID workerId;
        private LocalDate attendanceDate;
        private Instant checkIn;
        private Instant checkOut;
        private BigDecimal hoursWorked;
        private BigDecimal overtimeHours = BigDecimal.ZERO;
        private String attendanceStatus = "PRESENT";
        private UUID verifiedBy;
        private Instant verifiedAt;
        private String notes;
        @CreationTimestamp
        @jakarta.persistence.Column(updatable = false)
        private Instant createdAt;
    }

    @Entity(name = "WorkAssignment")
    @Table(name = "work_assignments")
    @Getter
    @Setter
    public static class WorkAssignment extends BaseEntity {
        private UUID workerId;
        private UUID businessId;
        private UUID bookingId;
        private UUID bookingAssignmentId;
        private String workDescription;
        private LocalDate workDate;
        private Instant scheduledStart;
        private Instant scheduledEnd;
        private BigDecimal hoursWorked;
        private Integer tripsCompleted;
        private Integer eventsCompleted;
        private BigDecimal revenueGenerated;
        private String workStatus = "ASSIGNED";
        private String completionNotes;
        private UUID proofDocumentId;
        private Instant submittedAt;
        private UUID verifiedBy;
        private Instant verifiedAt;
        private String rejectionReason;
        private UUID assignedBy;
        @Version
        private long version;
        @CreationTimestamp
        @jakarta.persistence.Column(updatable = false)
        private Instant createdAt;
    }

    @Entity(name = "EmployeeLeave")
    @Table(name = "employee_leaves")
    @Getter
    @Setter
    public static class EmployeeLeave extends BaseEntity {
        private UUID workerId;
        private String leaveType;
        private LocalDate startDate;
        private LocalDate endDate;
        private String reason;
        private String status = "PENDING";
        private UUID decidedBy;
        private Instant decidedAt;
        @CreationTimestamp
        @jakarta.persistence.Column(updatable = false)
        private Instant createdAt;
    }

    @Entity(name = "SalaryRecord")
    @Table(name = "salary_records")
    @Getter
    @Setter
    public static class SalaryRecord extends BaseEntity {
        private UUID workerId;
        private UUID workAssignmentId;
        private LocalDate periodStart;
        private LocalDate periodEnd;
        private String salaryType;
        private BigDecimal units = BigDecimal.ZERO;
        private BigDecimal basicAmount;
        private BigDecimal overtimeAmount = BigDecimal.ZERO;
        private BigDecimal bonus = BigDecimal.ZERO;
        private BigDecimal deduction = BigDecimal.ZERO;
        private BigDecimal totalSalary;
        private String paymentStatus = "DRAFT";
        private UUID createdBy;
        private UUID approvedBy;
        private Instant approvedAt;
        private Instant paidAt;
        private String paymentReference;
        private UUID transactionId;
        private LocalDate salaryDate;
        @Version
        private long version;
        @CreationTimestamp
        @jakarta.persistence.Column(updatable = false)
        private Instant createdAt;
    }

    @Entity(name = "SalaryComponent")
    @Table(name = "salary_components")
    @Getter
    @Setter
    public static class SalaryComponent extends BaseEntity {
        private UUID salaryRecordId;
        private String componentType;
        private String name;
        private BigDecimal amount;
        @CreationTimestamp
        @jakarta.persistence.Column(updatable = false)
        private Instant createdAt;
    }
}
