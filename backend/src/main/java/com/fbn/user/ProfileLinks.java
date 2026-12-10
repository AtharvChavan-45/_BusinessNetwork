package com.fbn.user;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;

import java.util.List;
import java.util.UUID;

/** Resolves the shareholder / worker / customer profiles linked to a login account (one account, many dashboards). */
@Component
public class ProfileLinks {
    private final JdbcTemplate jdbc;

    public ProfileLinks(JdbcTemplate jdbc) { this.jdbc = jdbc; }

    public record Links(UUID shareholderId, UUID workerId, UUID customerId) {}

    public Links forUser(UUID userId) {
        return new Links(one("SELECT id FROM shareholders WHERE user_id = ?", userId),
                one("SELECT id FROM workers WHERE user_id = ?", userId),
                one("SELECT id FROM customers WHERE user_id = ?", userId));
    }

    private UUID one(String sql, UUID userId) {
        List<UUID> r = jdbc.queryForList(sql, UUID.class, userId);
        return r.isEmpty() ? null : r.get(0);
    }
}
