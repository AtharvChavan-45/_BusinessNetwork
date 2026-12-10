package com.fbn.common;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;

import java.time.Year;
import java.util.Map;

/** Produces readable, unique document numbers such as BK-2026-000042 from PostgreSQL sequences. */
@Component
public class NumberGenerator {
    private static final Map<String, String> SEQUENCES = Map.ofEntries(
            Map.entry("BK", "seq_booking"), Map.entry("PAY", "seq_payment"), Map.entry("TXN", "seq_transaction"),
            Map.entry("JE", "seq_journal"), Map.entry("EXP", "seq_expense"), Map.entry("RF", "seq_refund"),
            Map.entry("CMP", "seq_complaint"), Map.entry("CUS", "seq_customer"), Map.entry("EMP", "seq_worker"),
            Map.entry("SH", "seq_shareholder"), Map.entry("AST", "seq_asset"), Map.entry("CERT", "seq_certificate"));

    private final JdbcTemplate jdbc;

    public NumberGenerator(JdbcTemplate jdbc) { this.jdbc = jdbc; }

    public String next(String prefix) {
        String seq = SEQUENCES.get(prefix);
        if (seq == null) throw new IllegalArgumentException("Unknown number prefix " + prefix);
        Long n = jdbc.queryForObject("SELECT nextval('" + seq + "')", Long.class);
        return switch (prefix) {
            case "CUS", "EMP", "SH", "AST", "CERT" -> prefix + "-" + String.format("%04d", n);
            default -> prefix + "-" + Year.now().getValue() + "-" + String.format("%06d", n);
        };
    }
}
