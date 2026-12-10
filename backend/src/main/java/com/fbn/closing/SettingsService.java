package com.fbn.closing;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;

import java.math.BigDecimal;
import java.util.List;
import java.util.Map;

@Service
public class SettingsService {
    private final JdbcTemplate jdbc;

    public SettingsService(JdbcTemplate jdbc) { this.jdbc = jdbc; }

    public BigDecimal decimal(String key, String fallback) {
        List<String> v = jdbc.queryForList("SELECT setting_value FROM system_settings WHERE setting_key = ?", String.class, key);
        return new BigDecimal(v.isEmpty() ? fallback : v.get(0));
    }

    public List<Map<String, Object>> all() {
        return jdbc.queryForList("SELECT setting_key, setting_value, description, updated_at FROM system_settings ORDER BY setting_key");
    }

    public void update(String key, String value, java.util.UUID by) {
        try {
            BigDecimal v = new BigDecimal(value);
            if (v.signum() < 0) throw com.fbn.common.ApiException.badRequest("Setting values cannot be negative");
            if (key.endsWith("_percent") && v.compareTo(new BigDecimal("100")) > 0)
                throw com.fbn.common.ApiException.badRequest("A percentage cannot exceed 100");
        } catch (NumberFormatException e) {
            throw com.fbn.common.ApiException.badRequest("Setting value must be numeric");
        }
        int n = jdbc.update("UPDATE system_settings SET setting_value = ?, updated_by = ?, updated_at = now() WHERE setting_key = ?", value, by, key);
        if (n == 0) throw com.fbn.common.ApiException.notFound("Setting");
    }
}
