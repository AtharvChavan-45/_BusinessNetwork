package com.fbn.catalog;

import com.fbn.catalog.CatalogRepositories.ServiceRepository;
import com.fbn.common.ApiException;
import com.fbn.media.ImageService;
import jakarta.validation.Valid;
import org.springframework.http.HttpStatus;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.*;

import java.time.YearMonth;
import java.util.List;
import java.util.UUID;

@RestController
@RequestMapping("/api")
public class CatalogController {
    private final CatalogService service;
    private final ServiceRepository services;
    private final ImageService images;

    public CatalogController(CatalogService service, ServiceRepository services, ImageService images) {
        this.service = service;
        this.services = services;
        this.images = images;
    }

    /** Public browsing: active services of active businesses (no internal data). */
    @GetMapping("/public/services")
    public List<CatalogService.ServiceView> browse(@RequestParam(required = false) String q, @RequestParam(required = false) UUID businessId,
                                                   @RequestParam(required = false) String category) {
        return services.searchActive(q == null || q.isBlank() ? null : q.trim(), businessId, category == null || category.isBlank() ? null : category)
                .stream().map(service::view).toList();
    }

    @GetMapping("/public/services/{id}")
    public CatalogService.ServiceView publicService(@PathVariable UUID id) {
        var s = service.get(id);
        if (!"ACTIVE".equals(s.getStatus())) throw ApiException.notFound("Service");
        return service.view(s);
    }

    /** Replace a service's photo gallery (external https images with alt text + credit). */
    @PutMapping("/services/{id}/images")
    @PreAuthorize("hasAnyRole('SUPER_ADMIN','ADMIN')")
    public CatalogService.ServiceView updateImages(@PathVariable UUID id, @Valid @RequestBody ImageService.ImagesRequest input) {
        var s = service.get(id);
        images.replace(ImageService.SERVICE, id, input.images());
        return service.view(s);
    }

    @GetMapping("/public/services/{id}/calendar")
    public List<CatalogService.CalendarDay> calendar(@PathVariable UUID id, @RequestParam(required = false) String month) {
        YearMonth ym;
        try {
            ym = month == null || month.isBlank() ? YearMonth.now(java.time.ZoneId.of("Asia/Kolkata")) : YearMonth.parse(month);
        } catch (Exception e) {
            throw ApiException.badRequest("month must be YYYY-MM");
        }
        return service.calendar(id, ym);
    }

    @GetMapping("/services")
    @PreAuthorize("hasAnyRole('ADMIN','SUPER_ADMIN','ACCOUNTANT','SHAREHOLDER')")
    public List<CatalogService.ServiceView> all() {
        return services.findAllByOrderByServiceName().stream().map(service::view).toList();
    }

    @PostMapping("/services")
    @ResponseStatus(HttpStatus.CREATED)
    @PreAuthorize("hasAnyRole('ADMIN','SUPER_ADMIN')")
    public CatalogService.ServiceView create(@Valid @RequestBody CatalogService.ServiceRequest r) { return service.view(service.save(null, r)); }

    @PutMapping("/services/{id}")
    @PreAuthorize("hasAnyRole('ADMIN','SUPER_ADMIN')")
    public CatalogService.ServiceView update(@PathVariable UUID id, @Valid @RequestBody CatalogService.ServiceRequest r) {
        return service.view(service.save(id, r));
    }
}
