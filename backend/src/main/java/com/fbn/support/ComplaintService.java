package com.fbn.support;

import com.fbn.audit.AuditService;
import com.fbn.booking.BookingRepositories.BookingRepository;
import com.fbn.booking.BookingService;
import com.fbn.common.ApiException;
import com.fbn.common.NumberGenerator;
import com.fbn.customer.CustomerRepository;
import com.fbn.notification.NotificationService;
import com.fbn.notification.NotificationType;
import com.fbn.security.AuthUser;
import com.fbn.security.CurrentUser;
import com.fbn.support.SupportEntities.*;
import com.fbn.user.RoleName;
import com.fbn.user.UserRepository;
import com.fbn.worker.WorkerRepositories.WorkerRepository;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Instant;
import java.util.*;

/** Complaints from customers and workers with an auditable status history. */
@Service
public class ComplaintService {
    static final Set<String> CUSTOMER_TYPES = Set.of("BOOKING", "SERVICE_QUALITY", "PAYMENT", "WORKER", "REFUND", "OTHER");
    static final Set<String> WORKER_TYPES = Set.of("SALARY_DISPUTE", "ATTENDANCE_DISPUTE", "WORK_ASSIGNMENT", "ADMINISTRATIVE", "PAYMENT", "OTHER");

    private final ComplaintRepository complaints;
    private final ComplaintHistoryRepository history;
    private final CustomerRepository customers;
    private final WorkerRepository workers;
    private final BookingRepository bookings;
    private final BookingService bookingService;
    private final UserRepository users;
    private final NumberGenerator numbers;
    private final AuditService audit;
    private final NotificationService notifications;

    public ComplaintService(ComplaintRepository complaints, ComplaintHistoryRepository history, CustomerRepository customers, WorkerRepository workers,
                            BookingRepository bookings, BookingService bookingService, UserRepository users, NumberGenerator numbers,
                            AuditService audit, NotificationService notifications) {
        this.complaints = complaints;
        this.history = history;
        this.customers = customers;
        this.workers = workers;
        this.bookings = bookings;
        this.bookingService = bookingService;
        this.users = users;
        this.numbers = numbers;
        this.audit = audit;
        this.notifications = notifications;
    }

    public record CreateRequest(String complainantType, String complaintType, String subject, String description, String priority, UUID bookingId) {}
    public record AssignRequest(UUID assigneeUserId) {}
    public record StatusRequest(String status, String note) {}
    public record ComplaintView(Complaint complaint, List<ComplaintHistory> history) {}

    @Transactional
    public Complaint create(CreateRequest r) {
        AuthUser me = CurrentUser.get();
        if (r == null || r.subject() == null || r.subject().isBlank() || r.description() == null || r.description().isBlank() || r.complaintType() == null)
            throw ApiException.badRequest("complaintType, subject and description are required");
        String as = r.complainantType() != null ? r.complainantType() : (me.has(RoleName.WORKER) && !me.has(RoleName.CUSTOMER) ? "WORKER" : "CUSTOMER");
        Complaint c = new Complaint();
        c.setComplaintNumber(numbers.next("CMP"));
        c.setRaisedBy(me.id());
        c.setComplainantType(as);
        if ("WORKER".equals(as)) {
            var w = workers.findByUserId(me.id()).orElseThrow(() -> ApiException.forbidden("You do not have a worker profile"));
            if (!WORKER_TYPES.contains(r.complaintType())) throw ApiException.badRequest("Invalid complaint type for a worker");
            c.setWorkerId(w.getId());
        } else if ("CUSTOMER".equals(as)) {
            var cu = customers.findByUserId(me.id()).orElseThrow(() -> ApiException.forbidden("You do not have a customer profile"));
            if (!CUSTOMER_TYPES.contains(r.complaintType())) throw ApiException.badRequest("Invalid complaint type for a customer");
            c.setCustomerId(cu.getId());
        } else throw ApiException.badRequest("complainantType must be CUSTOMER or WORKER");
        if (r.bookingId() != null) {
            var b = bookings.findById(r.bookingId()).orElseThrow(() -> ApiException.notFound("Booking"));
            if ("CUSTOMER".equals(as)) bookingService.assertCanAccess(b, me);
            c.setBookingId(b.getId());
        }
        c.setComplaintType(r.complaintType());
        c.setSubject(r.subject().trim());
        c.setDescription(r.description().trim());
        if (r.priority() != null) {
            if (!Set.of("LOW", "MEDIUM", "HIGH").contains(r.priority())) throw ApiException.badRequest("Invalid priority");
            c.setPriority(r.priority());
        }
        complaints.save(c);
        addHistory(c, "CREATED", null, "OPEN", null, me.id());
        audit.log("COMPLAINT_CREATED", "Complaint", c.getId(), Map.of("type", c.getComplaintType(), "number", c.getComplaintNumber()));
        notifications.notifyRoles(List.of(RoleName.ADMIN), NotificationType.COMPLAINT_UPDATE, "New complaint " + c.getComplaintNumber(), c.getSubject(), "/admin/complaints/" + c.getId());
        return c;
    }

    @Transactional
    public Complaint assign(UUID id, AssignRequest r) {
        AuthUser me = CurrentUser.get();
        Complaint c = load(id);
        if (Set.of("CLOSED", "REJECTED").contains(c.getStatus())) throw ApiException.rule("Complaint is " + c.getStatus().toLowerCase());
        var assignee = users.findById(r.assigneeUserId()).orElseThrow(() -> ApiException.notFound("User"));
        if (assignee.getId().equals(c.getRaisedBy())) throw ApiException.rule("A complaint cannot be assigned to the person who raised it");
        String from = c.getStatus();
        c.setAssignedTo(assignee.getId());
        if ("OPEN".equals(from)) c.setStatus("ASSIGNED");
        addHistory(c, "ASSIGNED", from, c.getStatus(), "Assigned to " + assignee.getFullName(), me.id());
        notifications.notify(assignee.getId(), NotificationType.COMPLAINT_UPDATE, "Complaint assigned: " + c.getComplaintNumber(), c.getSubject(), "/admin/complaints/" + id);
        return c;
    }

    private static final Map<String, Set<String>> TRANSITIONS = Map.of(
            "OPEN", Set.of("IN_PROGRESS", "REJECTED"),
            "ASSIGNED", Set.of("IN_PROGRESS", "RESOLVED", "REJECTED"),
            "IN_PROGRESS", Set.of("RESOLVED", "REJECTED"),
            "RESOLVED", Set.of("CLOSED", "IN_PROGRESS"),
            "REJECTED", Set.of("CLOSED"),
            "CLOSED", Set.of());

    @Transactional
    public Complaint changeStatus(UUID id, StatusRequest r) {
        AuthUser me = CurrentUser.get();
        Complaint c = load(id);
        boolean raiser = c.getRaisedBy().equals(me.id());
        boolean handler = me.isAdmin() || me.id().equals(c.getAssignedTo());
        String to = r == null ? null : r.status();
        if (to == null || !TRANSITIONS.getOrDefault(c.getStatus(), Set.of()).contains(to))
            throw ApiException.rule("Cannot move a complaint from " + c.getStatus() + " to " + to);
        // The complainant may only close (accept) a resolution or reopen it; handling statuses are for staff.
        if (raiser && !handler) {
            if (!("RESOLVED".equals(c.getStatus()) && Set.of("CLOSED", "IN_PROGRESS").contains(to))) throw ApiException.forbidden("Only staff can change this status");
        } else if (!handler) throw ApiException.forbidden("You are not handling this complaint");
        if (Set.of("RESOLVED", "REJECTED").contains(to)) {
            if (r.note() == null || r.note().isBlank()) throw ApiException.badRequest("A resolution note is required");
            if (raiser && !me.isAdmin()) throw ApiException.rule("You cannot resolve your own complaint");
            c.setResolution(r.note());
            c.setResolvedAt(Instant.now());
        }
        String from = c.getStatus();
        c.setStatus(to);
        addHistory(c, "STATUS_CHANGED", from, to, r.note(), me.id());
        if (!raiser) notifications.notify(c.getRaisedBy(), NotificationType.COMPLAINT_UPDATE, "Complaint " + c.getComplaintNumber() + " is " + to.toLowerCase().replace('_', ' '),
                r.note() == null ? c.getSubject() : r.note(), "/complaints/" + id);
        return c;
    }

    @Transactional
    public ComplaintHistory comment(UUID id, String note) {
        AuthUser me = CurrentUser.get();
        Complaint c = load(id);
        assertCanView(c, me);
        if (note == null || note.isBlank()) throw ApiException.badRequest("Comment is empty");
        return addHistory(c, "COMMENT", c.getStatus(), c.getStatus(), note.trim(), me.id());
    }

    @Transactional(readOnly = true)
    public ComplaintView view(UUID id) {
        Complaint c = load(id);
        assertCanView(c, CurrentUser.get());
        return new ComplaintView(c, history.findByComplaintIdOrderByCreatedAt(id));
    }

    @Transactional(readOnly = true)
    public List<Complaint> list(String scope) {
        AuthUser me = CurrentUser.get();
        if ("assigned".equals(scope)) return complaints.findByAssignedToOrderByCreatedAtDesc(me.id());
        if (me.isAdmin() && !"mine".equals(scope)) return complaints.findAllByOrderByCreatedAtDesc();
        return complaints.findByRaisedByOrderByCreatedAtDesc(me.id());
    }

    private void assertCanView(Complaint c, AuthUser me) {
        if (me.isAdmin() || c.getRaisedBy().equals(me.id()) || me.id().equals(c.getAssignedTo())) return;
        throw ApiException.forbidden("You cannot view this complaint");
    }

    private ComplaintHistory addHistory(Complaint c, String action, String from, String to, String note, UUID actor) {
        ComplaintHistory h = new ComplaintHistory();
        h.setComplaintId(c.getId());
        h.setAction(action);
        h.setFromStatus(from);
        h.setToStatus(to);
        h.setNote(note);
        h.setActorUserId(actor);
        return history.save(h);
    }

    private Complaint load(UUID id) { return complaints.findById(id).orElseThrow(() -> ApiException.notFound("Complaint")); }
}
