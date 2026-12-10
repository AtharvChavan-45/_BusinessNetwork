package com.fbn.notification;

import com.fbn.config.FbnProperties;
import com.fbn.user.RoleName;
import com.fbn.user.UserRepository;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

import java.sql.Timestamp;
import java.time.LocalDate;
import java.util.*;

/**
 * Daily reminders (08:00 IST): asset maintenance, insurance and document expiry, and next-day bookings.
 * Idempotent per day — a reminder with the same title and link is not sent twice to the same user on the same day.
 */
@Component
public class ReminderScheduler {
    private static final Logger log = LoggerFactory.getLogger(ReminderScheduler.class);
    private final JdbcTemplate jdbc;
    private final NotificationService notifications;
    private final UserRepository users;
    private final FbnProperties props;

    public ReminderScheduler(JdbcTemplate jdbc, NotificationService notifications, UserRepository users, FbnProperties props) {
        this.jdbc = jdbc;
        this.notifications = notifications;
        this.users = users;
        this.props = props;
    }

    @Scheduled(cron = "0 0 8 * * *", zone = "Asia/Kolkata")
    @Transactional
    public int runDaily() {
        LocalDate today = LocalDate.now(props.zone());
        List<UUID> admins = users.findActiveUserIdsWithRoles(List.of(RoleName.ADMIN, RoleName.SUPER_ADMIN));
        int sent = 0;
        for (var a : jdbc.queryForList("""
                SELECT id, asset_code, asset_name, next_maintenance_date FROM assets
                WHERE next_maintenance_date IS NOT NULL AND next_maintenance_date <= ? AND status NOT IN ('SOLD','RETIRED')
                """, today.plusDays(7))) {
            String title = "Maintenance due: " + a.get("asset_code");
            sent += send(admins, NotificationType.ASSET_MAINTENANCE_DUE, title, a.get("asset_name") + " is due for maintenance on " + a.get("next_maintenance_date"), "/admin/assets/" + a.get("id"), today);
        }
        for (var a : jdbc.queryForList("""
                SELECT id, asset_code, asset_name, insurance_expiry FROM assets
                WHERE insurance_expiry IS NOT NULL AND insurance_expiry <= ? AND status NOT IN ('SOLD','RETIRED')
                """, today.plusDays(30))) {
            String title = "Insurance expiring: " + a.get("asset_code");
            sent += send(admins, NotificationType.INSURANCE_EXPIRING, title, a.get("asset_name") + " insurance expires on " + a.get("insurance_expiry"), "/admin/assets/" + a.get("id"), today);
        }
        for (var d : jdbc.queryForList("""
                SELECT id, document_name, document_type, expiry_date, owner_user_id, uploaded_by FROM documents
                WHERE is_latest AND expiry_date IS NOT NULL AND expiry_date <= ?
                """, today.plusDays(30))) {
            Set<UUID> to = new LinkedHashSet<>(admins);
            if (d.get("owner_user_id") != null) to.add((UUID) d.get("owner_user_id"));
            String title = "Document expiring: " + d.get("document_name");
            sent += send(to, NotificationType.DOCUMENT_EXPIRING, title, d.get("document_type") + " expires on " + d.get("expiry_date"), "/documents/" + d.get("id"), today);
        }
        for (var b : jdbc.queryForList("""
                SELECT k.id, k.booking_number, k.service_start, c.user_id FROM bookings k JOIN customers c ON c.id = k.customer_id
                WHERE k.booking_status = 'CONFIRMED' AND k.service_start >= ? AND k.service_start < ? AND c.user_id IS NOT NULL
                """, Timestamp.from(today.plusDays(1).atStartOfDay(props.zone()).toInstant()), Timestamp.from(today.plusDays(2).atStartOfDay(props.zone()).toInstant()))) {
            sent += send(List.of((UUID) b.get("user_id")), NotificationType.GENERAL, "Reminder: booking " + b.get("booking_number") + " tomorrow",
                    "Your booking starts at " + b.get("service_start"), "/customer/bookings/" + b.get("id"), today);
        }
        if (sent > 0) log.info("Daily reminders sent: {}", sent);
        return sent;
    }

    private int send(Collection<UUID> userIds, NotificationType type, String title, String message, String link, LocalDate today) {
        int n = 0;
        for (UUID u : new LinkedHashSet<>(userIds)) {
            Long dup = jdbc.queryForObject("SELECT count(*) FROM notifications WHERE user_id = ? AND title = ? AND link = ? AND created_at >= ?",
                    Long.class, u, title, link, Timestamp.from(today.atStartOfDay(props.zone()).toInstant()));
            if (dup != null && dup > 0) continue;
            notifications.notify(u, type, title, message, link);
            n++;
        }
        return n;
    }
}
