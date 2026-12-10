package com.fbn.asset;

import com.fbn.catalog.CatalogEntities.*;
import com.fbn.catalog.CatalogRepositories.*;
import com.fbn.common.ApiException;
import com.fbn.config.FbnProperties;
import jakarta.validation.Valid;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.http.HttpStatus;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.*;

import java.time.LocalDate;
import java.util.List;
import java.util.Map;
import java.util.UUID;

@RestController
@RequestMapping("/api/assets")
@PreAuthorize("hasAnyRole('ADMIN','SUPER_ADMIN','ACCOUNTANT','SHAREHOLDER')")
public class AssetController {
    private final AssetService service;
    private final AssetRepository assets;
    private final MaintenanceRepository maintenance;
    private final AssetDocumentRepository docs;
    private final ReservationRepository reservations;
    private final FbnProperties props;

    public AssetController(AssetService service, AssetRepository assets, MaintenanceRepository maintenance, AssetDocumentRepository docs,
                           ReservationRepository reservations, FbnProperties props) {
        this.service = service;
        this.assets = assets;
        this.maintenance = maintenance;
        this.docs = docs;
        this.reservations = reservations;
        this.props = props;
    }

    @GetMapping
    public List<AssetService.AssetView> list(@RequestParam(required = false) UUID businessId) {
        var list = businessId == null ? assets.findAllByOrderByAssetCode() : assets.findByBusinessIdOrderByAssetCode(businessId);
        return list.stream().map(service::view).toList();
    }

    @GetMapping("/{id}")
    public AssetService.AssetView get(@PathVariable UUID id) { return service.view(service.get(id)); }

    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    @PreAuthorize("hasAnyRole('ADMIN','SUPER_ADMIN')")
    public AssetService.AssetView create(@Valid @RequestBody AssetService.AssetRequest r) { return service.view(service.create(r)); }

    @PutMapping("/{id}")
    @PreAuthorize("hasAnyRole('ADMIN','SUPER_ADMIN')")
    public AssetService.AssetView update(@PathVariable UUID id, @Valid @RequestBody AssetService.AssetRequest r) { return service.view(service.update(id, r)); }

    @GetMapping("/{id}/maintenance")
    public List<AssetMaintenance> maintenance(@PathVariable UUID id) { return maintenance.findByAssetIdOrderByMaintenanceDateDesc(id); }

    @PostMapping("/{id}/maintenance")
    @PreAuthorize("hasAnyRole('ADMIN','SUPER_ADMIN')")
    public AssetMaintenance addMaintenance(@PathVariable UUID id, @Valid @RequestBody AssetService.MaintenanceRequest r) {
        return service.addMaintenance(id, r);
    }

    @PutMapping("/maintenance/{maintenanceId}/status")
    @PreAuthorize("hasAnyRole('ADMIN','SUPER_ADMIN')")
    public AssetMaintenance maintenanceStatus(@PathVariable UUID maintenanceId, @RequestBody Map<String, String> body) {
        return service.updateMaintenanceStatus(maintenanceId, body.get("status"));
    }

    @GetMapping("/{id}/documents")
    public List<AssetDocument> documents(@PathVariable UUID id) { return docs.findByAssetIdOrderByUploadedAtDesc(id); }

    @PostMapping("/{id}/documents")
    @PreAuthorize("hasAnyRole('ADMIN','SUPER_ADMIN')")
    public AssetDocument linkDocument(@PathVariable UUID id, @Valid @RequestBody AssetService.AssetDocRequest r) { return service.linkDocument(id, r); }

    @GetMapping("/{id}/reservations")
    public List<Reservation> reservations(@PathVariable UUID id) { return reservations.forAsset(id); }

    @PostMapping("/{id}/blocks")
    @PreAuthorize("hasAnyRole('ADMIN','SUPER_ADMIN')")
    public Reservation block(@PathVariable UUID id, @Valid @RequestBody AssetService.BlockRequest r) { return service.block(id, r); }

    @GetMapping("/{id}/utilization")
    public Map<String, Object> utilization(@PathVariable UUID id,
                                           @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate from,
                                           @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate to) {
        LocalDate t = to == null ? LocalDate.now(props.zone()) : to;
        LocalDate f = from == null ? t.minusDays(29) : from;
        if (f.isAfter(t)) throw ApiException.badRequest("from must be before to");
        return service.utilization(id, f, t);
    }
}
