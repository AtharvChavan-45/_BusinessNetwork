package com.fbn.closing;

import com.fbn.closing.ClosingEntities.*;
import com.fbn.common.ApiException;
import com.fbn.security.CurrentUser;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.*;

import java.time.YearMonth;
import java.util.List;
import java.util.Map;
import java.util.UUID;

@RestController
@RequestMapping("/api/closing")
public class ClosingController {
    private final ClosingService closing;
    private final PeriodRepository periods;
    private final ClosingRecordRepository records;
    private final SettingsService settings;

    public ClosingController(ClosingService closing, PeriodRepository periods, ClosingRecordRepository records, SettingsService settings) {
        this.closing = closing;
        this.periods = periods;
        this.records = records;
        this.settings = settings;
    }

    @GetMapping("/periods")
    @PreAuthorize("hasAnyRole('SHAREHOLDER','ACCOUNTANT','ADMIN','SUPER_ADMIN')")
    public List<FinancialPeriod> periods() { return periods.findAllByOrderByStartDateDesc(); }

    @GetMapping("/periods/{id}")
    @PreAuthorize("hasAnyRole('SHAREHOLDER','ACCOUNTANT','ADMIN','SUPER_ADMIN')")
    public Map<String, Object> period(@PathVariable UUID id) {
        FinancialPeriod p = periods.findById(id).orElseThrow(() -> ApiException.notFound("Financial period"));
        var rec = records.findByFinancialPeriodId(id).orElse(null);
        return Map.of("period", p, "closing", rec == null ? Map.of() : rec);
    }

    @GetMapping("/runs")
    @PreAuthorize("hasAnyRole('ACCOUNTANT','ADMIN','SUPER_ADMIN')")
    public List<ClosingRecord> runs() { return records.findAllByOrderByStartedAtDesc(); }

    /** Manual trigger (e.g. after the scheduler was down). Idempotent — a closed month returns the existing result. */
    @PostMapping("/run")
    @PreAuthorize("hasAnyRole('ACCOUNTANT','SUPER_ADMIN')")
    public ClosingService.Result run(@RequestParam String month) {
        YearMonth ym;
        try {
            ym = YearMonth.parse(month);
        } catch (Exception e) {
            throw ApiException.badRequest("month must be YYYY-MM");
        }
        return closing.close(ym, "MANUAL");
    }

    @GetMapping("/settings")
    @PreAuthorize("hasAnyRole('ACCOUNTANT','ADMIN','SUPER_ADMIN')")
    public List<Map<String, Object>> settings() { return settings.all(); }

    public record SettingUpdate(String value) {}

    @PutMapping("/settings/{key}")
    @PreAuthorize("hasRole('SUPER_ADMIN')")
    public void updateSetting(@PathVariable String key, @RequestBody SettingUpdate body) {
        if (body == null || body.value() == null || body.value().isBlank()) throw ApiException.badRequest("value is required");
        settings.update(key, body.value().trim(), CurrentUser.get().id());
    }
}
