package com.fbn.worker;

import com.fbn.worker.WorkerEntities.*;
import jakarta.persistence.LockModeType;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

public final class WorkerRepositories {
    private WorkerRepositories() {}

    public interface WorkerRepository extends JpaRepository<Worker, UUID> {
        Optional<Worker> findByUserId(UUID userId);
        List<Worker> findAllByOrderByEmployeeCode();
        List<Worker> findByStatusOrderByEmployeeCode(String status);
    }

    public interface AttendanceRepository extends JpaRepository<Attendance, UUID> {
        Optional<Attendance> findByWorkerIdAndAttendanceDate(UUID workerId, LocalDate date);
        List<Attendance> findByWorkerIdAndAttendanceDateBetweenOrderByAttendanceDate(UUID workerId, LocalDate from, LocalDate to);
        List<Attendance> findByAttendanceDateBetweenOrderByAttendanceDateDesc(LocalDate from, LocalDate to);
    }

    public interface WorkAssignmentRepository extends JpaRepository<WorkAssignment, UUID> {
        List<WorkAssignment> findByWorkerIdOrderByWorkDateDesc(UUID workerId);
        List<WorkAssignment> findByBookingId(UUID bookingId);
        List<WorkAssignment> findByWorkerIdAndWorkStatusAndWorkDateBetween(UUID workerId, String status, LocalDate from, LocalDate to);
        List<WorkAssignment> findByWorkStatusOrderByWorkDateDesc(String status);
        List<WorkAssignment> findAllByOrderByWorkDateDesc();

        @Lock(LockModeType.PESSIMISTIC_WRITE)
        @Query("select w from WorkAssignment w where w.id = :id")
        Optional<WorkAssignment> findForUpdate(@Param("id") UUID id);
    }

    public interface LeaveRepository extends JpaRepository<EmployeeLeave, UUID> {
        List<EmployeeLeave> findByWorkerIdOrderByStartDateDesc(UUID workerId);
        List<EmployeeLeave> findAllByOrderByCreatedAtDesc();

        @Query("select count(l) > 0 from EmployeeLeave l where l.workerId = :w and l.status in ('PENDING','APPROVED') and l.startDate <= :to and l.endDate >= :from")
        boolean overlaps(@Param("w") UUID workerId, @Param("from") LocalDate from, @Param("to") LocalDate to);

        @Query("select l from EmployeeLeave l where l.workerId = :w and l.status = 'APPROVED' and l.startDate <= :to and l.endDate >= :from")
        List<EmployeeLeave> approvedIn(@Param("w") UUID workerId, @Param("from") LocalDate from, @Param("to") LocalDate to);
    }

    public interface SalaryRepository extends JpaRepository<SalaryRecord, UUID> {
        List<SalaryRecord> findByWorkerIdOrderByPeriodStartDesc(UUID workerId);
        List<SalaryRecord> findAllByOrderByPeriodStartDescCreatedAtDesc();

        @Lock(LockModeType.PESSIMISTIC_WRITE)
        @Query("select s from SalaryRecord s where s.id = :id")
        Optional<SalaryRecord> findForUpdate(@Param("id") UUID id);

        @Query("select coalesce(sum(s.totalSalary),0) from SalaryRecord s where s.paymentStatus = 'PAID' and s.periodStart >= :from and s.periodEnd <= :to")
        BigDecimal paidBetween(@Param("from") LocalDate from, @Param("to") LocalDate to);
    }

    public interface SalaryComponentRepository extends JpaRepository<SalaryComponent, UUID> {
        List<SalaryComponent> findBySalaryRecordId(UUID salaryRecordId);
    }
}
