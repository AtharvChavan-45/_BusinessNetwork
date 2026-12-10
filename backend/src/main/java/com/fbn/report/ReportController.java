package com.fbn.report;

import com.fbn.audit.AuditService;
import com.fbn.common.ApiException;
import com.fbn.config.FbnProperties;
import com.fbn.security.AuthUser;
import com.fbn.security.CurrentUser;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.http.ContentDisposition;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.bind.annotation.*;

import java.time.LocalDate;
import java.util.Map;
import java.util.UUID;

@RestController
@RequestMapping("/api")
public class ReportController {
    private final ReportService reports;
    private final DashboardService dashboards;
    private final AuditService audit;
    private final FbnProperties props;

    public ReportController(ReportService reports, DashboardService dashboards, AuditService audit, FbnProperties props) {
        this.reports = reports;
        this.dashboards = dashboards;
        this.audit = audit;
        this.props = props;
    }

    @GetMapping("/dashboard/admin")
    @PreAuthorize("hasAnyRole('ADMIN','SUPER_ADMIN')")
    public Map<String, Object> admin() { return dashboards.admin(); }

    @GetMapping("/dashboard/accountant")
    @PreAuthorize("hasAnyRole('ACCOUNTANT','SUPER_ADMIN')")
    public Map<String, Object> accountant() { return dashboards.accountant(); }

    @GetMapping("/dashboard/shareholder")
    @PreAuthorize("hasAnyRole('SHAREHOLDER','SUPER_ADMIN')")
    public Map<String, Object> shareholder() { return dashboards.shareholder(CurrentUser.get()); }

    @GetMapping("/dashboard/worker")
    @PreAuthorize("hasRole('WORKER')")
    public Map<String, Object> worker() { return dashboards.worker(CurrentUser.get()); }

    @GetMapping("/dashboard/customer")
    @PreAuthorize("hasRole('CUSTOMER')")
    public Map<String, Object> customer() { return dashboards.customer(CurrentUser.get()); }

    @GetMapping("/reports")
    @PreAuthorize("hasAnyRole('SHAREHOLDER','ACCOUNTANT','ADMIN','SUPER_ADMIN')")
    public Map<String, String> catalog() { return ReportService.CATALOG; }

    @GetMapping("/reports/{key}")
    @PreAuthorize("hasAnyRole('SHAREHOLDER','ACCOUNTANT','ADMIN','SUPER_ADMIN')")
    public ReportService.Report view(@PathVariable String key,
                                     @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate from,
                                     @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate to,
                                     @RequestParam(required = false) UUID businessId) {
        return reports.build(key, from, to, businessId, CurrentUser.get(), props.zone());
    }

    @GetMapping("/reports/{key}/export")
    @PreAuthorize("hasAnyRole('SHAREHOLDER','ACCOUNTANT','ADMIN','SUPER_ADMIN')")
    @Transactional
    public ResponseEntity<byte[]> export(@PathVariable String key, @RequestParam(defaultValue = "csv") String format,
                                         @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate from,
                                         @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate to,
                                         @RequestParam(required = false) UUID businessId) {
        AuthUser me = CurrentUser.get();
        var r = reports.build(key, from, to, businessId, me, props.zone());
        byte[] body;
        MediaType type;
        String ext;
        switch (format.toLowerCase()) {
            case "csv" -> { body = TableExporter.csv(r.rows(), r.columns()); type = new MediaType("text", "csv", java.nio.charset.StandardCharsets.UTF_8); ext = "csv"; }
            case "pdf" -> { body = TableExporter.pdf(r.title(), "Exported by " + me.fullName(), r.rows(), r.columns()); type = MediaType.APPLICATION_PDF; ext = "pdf"; }
            default -> throw ApiException.badRequest("format must be csv or pdf");
        }
        audit.log("REPORT_EXPORTED", "Report", null, Map.of("report", key, "format", ext, "rows", r.rows().size()));
        return ResponseEntity.ok().contentType(type)
                .header(HttpHeaders.CONTENT_DISPOSITION, ContentDisposition.attachment().filename(key + "-" + LocalDate.now(props.zone()) + "." + ext).build().toString())
                .body(body);
    }

}
