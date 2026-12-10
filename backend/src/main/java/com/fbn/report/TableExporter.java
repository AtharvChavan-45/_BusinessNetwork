package com.fbn.report;

import com.lowagie.text.*;
import com.lowagie.text.pdf.PdfPCell;
import com.lowagie.text.pdf.PdfPTable;
import com.lowagie.text.pdf.PdfWriter;

import java.io.ByteArrayOutputStream;
import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;

/** Renders tabular report rows as CSV (RFC 4180, formula-injection safe) or a landscape PDF table. */
public final class TableExporter {
    private TableExporter() {}

    public static byte[] csv(List<Map<String, Object>> rows, List<String> columns) {
        StringBuilder sb = new StringBuilder("﻿"); // BOM so Excel opens UTF-8 (₹) correctly
        sb.append(String.join(",", columns.stream().map(TableExporter::cell).toList())).append("\r\n");
        for (Map<String, Object> r : rows) {
            List<String> vals = new ArrayList<>();
            for (String c : columns) vals.add(cell(r.get(c)));
            sb.append(String.join(",", vals)).append("\r\n");
        }
        return sb.toString().getBytes(StandardCharsets.UTF_8);
    }

    static String cell(Object v) {
        if (v == null) return "";
        String s = v.toString();
        // neutralise spreadsheet formula injection
        if (!s.isEmpty() && "=+-@\t\r".indexOf(s.charAt(0)) >= 0 && !s.matches("-?\\d+(\\.\\d+)?")) s = "'" + s;
        if (s.contains(",") || s.contains("\"") || s.contains("\n") || s.contains("\r")) s = "\"" + s.replace("\"", "\"\"") + "\"";
        return s;
    }

    public static byte[] pdf(String title, String subtitle, List<Map<String, Object>> rows, List<String> columns) {
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        Document d = new Document(PageSize.A4.rotate(), 24, 24, 24, 24);
        PdfWriter.getInstance(d, out);
        d.open();
        d.add(new Paragraph(title, FontFactory.getFont(FontFactory.HELVETICA_BOLD, 14)));
        if (subtitle != null) d.add(new Paragraph(subtitle, FontFactory.getFont(FontFactory.HELVETICA, 9)));
        d.add(new Paragraph("Generated " + Instant.now() + " — Friends Business Network", FontFactory.getFont(FontFactory.HELVETICA, 8)));
        d.add(new Paragraph(" "));
        if (columns.isEmpty()) {
            d.add(new Paragraph("No data"));
        } else {
            PdfPTable t = new PdfPTable(columns.size());
            t.setWidthPercentage(100);
            Font hf = FontFactory.getFont(FontFactory.HELVETICA_BOLD, 7);
            Font cf = FontFactory.getFont(FontFactory.HELVETICA, 7);
            for (String c : columns) {
                PdfPCell cell = new PdfPCell(new Phrase(c, hf));
                cell.setGrayFill(0.9f);
                t.addCell(cell);
            }
            t.setHeaderRows(1);
            for (Map<String, Object> r : rows) for (String c : columns) t.addCell(new Phrase(r.get(c) == null ? "" : r.get(c).toString(), cf));
            d.add(t);
            if (rows.isEmpty()) d.add(new Paragraph("No rows for the selected filters."));
        }
        d.close();
        return out.toByteArray();
    }

    public static List<String> columnsOf(List<Map<String, Object>> rows) {
        return rows.isEmpty() ? List.of() : new ArrayList<>(rows.get(0).keySet());
    }
}
