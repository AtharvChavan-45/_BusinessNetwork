package com.fbn.unit;

import com.fbn.report.TableExporter;
import org.junit.jupiter.api.Test;

import java.nio.charset.StandardCharsets;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;

class TableExporterTest {
    @Test
    void csvNeutralisesFormulaInjectionAndQuotes() {
        Map<String, Object> row = new LinkedHashMap<>();
        row.put("description", "=HYPERLINK(\"http://evil\")");
        row.put("amount", "-250.00");
        row.put("note", "a, b");
        String csv = new String(TableExporter.csv(List.of(row), List.of("description", "amount", "note")), StandardCharsets.UTF_8);
        assertThat(csv).contains("\"'=HYPERLINK(\"\"http://evil\"\")\"");
        assertThat(csv).contains(",-250.00,");          // negative numbers are not mangled
        assertThat(csv).contains("\"a, b\"");
    }

    @Test
    void pdfIsAValidPdf() {
        byte[] pdf = TableExporter.pdf("Test", null, List.of(Map.of("a", 1)), List.of("a"));
        assertThat(new String(pdf, 0, 4, StandardCharsets.US_ASCII)).isEqualTo("%PDF");
    }
}
