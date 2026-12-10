package com.fbn.asset;

import com.fbn.approval.ApprovalService;
import com.fbn.approval.ApprovalType;
import com.fbn.audit.AuditService;
import com.fbn.catalog.CatalogEntities.*;
import com.fbn.catalog.CatalogRepositories.*;
import com.fbn.common.ApiException;
import com.fbn.common.Money;
import com.fbn.common.NumberGenerator;
import com.fbn.config.FbnProperties;
import com.fbn.document.DocumentRepository;
import com.fbn.finance.ExpenseEntities.Expense;
import com.fbn.finance.ExpenseRepository;
import com.fbn.security.CurrentUser;
import jakarta.validation.constraints.*;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.time.temporal.ChronoUnit;
import java.util.*;

@Service
public class AssetService {
    private final AssetRepository assets;
    private final MaintenanceRepository maintenance;
    private final AssetDocumentRepository assetDocs;
    private final ReservationRepository reservations;
    private final DocumentRepository documents;
    private final ExpenseRepository expenses;
    private final ApprovalService approvals;
    private final NumberGenerator numbers;
    private final AuditService audit;
    private final FbnProperties props;

    public AssetService(AssetRepository assets, MaintenanceRepository maintenance, AssetDocumentRepository assetDocs,
                        ReservationRepository reservations, DocumentRepository documents, ExpenseRepository expenses,
                        ApprovalService approvals, NumberGenerator numbers, AuditService audit, FbnProperties props) {
        this.assets = assets;
        this.maintenance = maintenance;
        this.assetDocs = assetDocs;
        this.reservations = reservations;
        this.documents = documents;
        this.expenses = expenses;
        this.approvals = approvals;
        this.numbers = numbers;
        this.audit = audit;
        this.props = props;
    }

    public record AssetRequest(UUID businessId, @NotBlank @Size(max = 150) String assetName, @NotBlank @Size(max = 60) String assetCategory,
                               @Min(1) Integer totalQuantity, @Size(max = 30) String registrationNumber, LocalDate purchaseDate,
                               @DecimalMin("0") BigDecimal purchasePrice, String ownershipType, @Size(max = 200) String legalOwner,
                               String currentCondition, @Size(max = 60) String insurancePolicyNumber, LocalDate insuranceExpiry,
                               @Min(1) Integer usefulLifeMonths, @DecimalMin("0") BigDecimal salvageValue, LocalDate nextMaintenanceDate,
                               UUID purchaseExpenseId, String status, @DecimalMin("0") BigDecimal resaleValue, LocalDate resaleDate) {}

    public record AssetView(UUID id, UUID businessId, String assetCode, String assetName, String assetCategory, int totalQuantity,
                            String registrationNumber, LocalDate purchaseDate, BigDecimal purchasePrice, String ownershipType,
                            String legalOwner, String currentCondition, String insurancePolicyNumber, LocalDate insuranceExpiry,
                            Integer usefulLifeMonths, BigDecimal salvageValue, BigDecimal accumulatedDepreciation, BigDecimal bookValue,
                            LocalDate nextMaintenanceDate, BigDecimal resaleValue, LocalDate resaleDate, String status,
                            UUID purchaseApprovalId) {}

    public AssetView view(Asset a) {
        BigDecimal dep = accumulatedDepreciation(a, LocalDate.now(props.zone()));
        BigDecimal book = a.getPurchasePrice() == null ? null : Money.round(a.getPurchasePrice().subtract(dep));
        return new AssetView(a.getId(), a.getBusinessId(), a.getAssetCode(), a.getAssetName(), a.getAssetCategory(), a.getTotalQuantity(),
                a.getRegistrationNumber(), a.getPurchaseDate(), a.getPurchasePrice(), a.getOwnershipType(), a.getLegalOwner(),
                a.getCurrentCondition(), a.getInsurancePolicyNumber(), a.getInsuranceExpiry(), a.getUsefulLifeMonths(), a.getSalvageValue(),
                dep, book, a.getNextMaintenanceDate(), a.getResaleValue(), a.getResaleDate(), a.getStatus(), a.getPurchaseApprovalId());
    }

    /**
     * Registers an asset. Purchases above the delegated ASSET_PURCHASE limit must reference an approved/paid
     * ASSET_PURCHASE expense (which itself went through the shareholder approval workflow).
     */
    @Transactional
    public Asset create(AssetRequest r) {
        Asset a = new Asset();
        a.setAssetCode(numbers.next("AST"));
        apply(a, r);
        BigDecimal price = r.purchasePrice() == null ? BigDecimal.ZERO : r.purchasePrice();
        if (r.purchaseExpenseId() != null) {
            Expense e = expenses.findById(r.purchaseExpenseId()).orElseThrow(() -> ApiException.notFound("Purchase expense"));
            if (!"ASSET_PURCHASE".equals(e.getExpenseCategory()) || !Set.of("APPROVED", "PAID").contains(e.getStatus())) {
                throw ApiException.rule("The linked expense must be an approved ASSET_PURCHASE expense");
            }
            if (e.getAssetId() != null) throw ApiException.conflict("That purchase expense is already linked to another asset");
            a.setPurchaseApprovalId(e.getApprovalId());
            assets.save(a);
            e.setAssetId(a.getId());
        } else if (price.signum() > 0 && !approvals.withinDelegatedLimit(ApprovalType.ASSET_PURCHASE, price)) {
            throw ApiException.rule("Assets costing more than the delegated limit must be purchased through an approved ASSET_PURCHASE expense request");
        } else {
            assets.save(a);
        }
        audit.log("ASSET_CREATED", "Asset", a.getId(), Map.of("code", a.getAssetCode(), "name", a.getAssetName(), "price", String.valueOf(price)));
        return a;
    }

    @Transactional
    public Asset update(UUID id, AssetRequest r) {
        Asset a = get(id);
        AssetView before = view(a);
        if (r.purchasePrice() != null && a.getPurchasePrice() != null && r.purchasePrice().compareTo(a.getPurchasePrice()) != 0) {
            throw ApiException.rule("Purchase price is part of the accounting record and cannot be edited");
        }
        apply(a, r);
        audit.log("ASSET_UPDATED", "Asset", id, before, view(a));
        return a;
    }

    private void apply(Asset a, AssetRequest r) {
        a.setBusinessId(r.businessId());
        a.setAssetName(r.assetName().trim());
        a.setAssetCategory(r.assetCategory().trim());
        a.setTotalQuantity(r.totalQuantity() == null ? 1 : r.totalQuantity());
        a.setRegistrationNumber(r.registrationNumber() == null || r.registrationNumber().isBlank() ? null : r.registrationNumber().trim().toUpperCase());
        a.setPurchaseDate(r.purchaseDate());
        if (a.getPurchasePrice() == null && r.purchasePrice() != null) a.setPurchasePrice(Money.round(r.purchasePrice()));
        a.setOwnershipType(r.ownershipType() == null ? "COMPANY_OWNED" : r.ownershipType());
        a.setLegalOwner(r.legalOwner());
        a.setCurrentCondition(r.currentCondition() == null ? "GOOD" : r.currentCondition());
        a.setInsurancePolicyNumber(r.insurancePolicyNumber());
        a.setInsuranceExpiry(r.insuranceExpiry());
        a.setUsefulLifeMonths(r.usefulLifeMonths());
        a.setSalvageValue(r.salvageValue() == null ? BigDecimal.ZERO : Money.round(r.salvageValue()));
        a.setNextMaintenanceDate(r.nextMaintenanceDate());
        if (r.status() != null) a.setStatus(r.status());
        a.setResaleValue(r.resaleValue());
        a.setResaleDate(r.resaleDate());
    }

    public Asset get(UUID id) {
        return assets.findById(id).orElseThrow(() -> ApiException.notFound("Asset"));
    }

    /** Straight-line depreciation: (cost − salvage) / useful life, per completed month since purchase. */
    public static BigDecimal monthlyDepreciation(Asset a) {
        if (a.getPurchasePrice() == null || a.getUsefulLifeMonths() == null || a.getPurchaseDate() == null) return Money.ZERO;
        BigDecimal base = a.getPurchasePrice().subtract(Money.nz(a.getSalvageValue()));
        if (base.signum() <= 0) return Money.ZERO;
        return base.divide(BigDecimal.valueOf(a.getUsefulLifeMonths()), 2, RoundingMode.HALF_UP);
    }

    public static BigDecimal accumulatedDepreciation(Asset a, LocalDate asOf) {
        BigDecimal monthly = monthlyDepreciation(a);
        if (monthly.signum() == 0) return Money.ZERO;
        long months = Math.max(0, ChronoUnit.MONTHS.between(a.getPurchaseDate().withDayOfMonth(1), asOf.withDayOfMonth(1)));
        months = Math.min(months, a.getUsefulLifeMonths());
        BigDecimal max = a.getPurchasePrice().subtract(Money.nz(a.getSalvageValue()));
        return Money.round(monthly.multiply(BigDecimal.valueOf(months)).min(max));
    }

    // ------------------------------------------------------------------ maintenance
    public record MaintenanceRequest(@NotBlank String maintenanceType, @Size(max = 2000) String description, @NotNull LocalDate maintenanceDate,
                                     @DecimalMin("0") BigDecimal cost, @Size(max = 150) String serviceProvider, LocalDate nextMaintenanceDate,
                                     String status, UUID expenseId) {}

    @Transactional
    public AssetMaintenance addMaintenance(UUID assetId, MaintenanceRequest r) {
        Asset a = get(assetId);
        AssetMaintenance m = new AssetMaintenance();
        m.setAssetId(assetId);
        m.setMaintenanceType(r.maintenanceType());
        m.setDescription(r.description());
        m.setMaintenanceDate(r.maintenanceDate());
        m.setCost(r.cost() == null ? Money.ZERO : Money.round(r.cost()));
        m.setServiceProvider(r.serviceProvider());
        m.setNextMaintenanceDate(r.nextMaintenanceDate());
        m.setStatus(r.status() == null ? "SCHEDULED" : r.status());
        m.setExpenseId(r.expenseId());
        m.setCreatedBy(CurrentUser.get().id());
        maintenance.save(m);
        if (r.nextMaintenanceDate() != null) a.setNextMaintenanceDate(r.nextMaintenanceDate());
        if ("IN_PROGRESS".equals(m.getStatus())) a.setStatus("MAINTENANCE");
        audit.log("MAINTENANCE_ADDED", "Asset", assetId, Map.of("type", m.getMaintenanceType(), "date", m.getMaintenanceDate(), "cost", m.getCost()));
        return m;
    }

    @Transactional
    public AssetMaintenance updateMaintenanceStatus(UUID maintenanceId, String status) {
        AssetMaintenance m = maintenance.findById(maintenanceId).orElseThrow(() -> ApiException.notFound("Maintenance record"));
        if (!Set.of("SCHEDULED", "IN_PROGRESS", "COMPLETED", "CANCELLED").contains(status)) throw ApiException.badRequest("Invalid status");
        m.setStatus(status);
        Asset a = get(m.getAssetId());
        if ("IN_PROGRESS".equals(status)) a.setStatus("MAINTENANCE");
        if (Set.of("COMPLETED", "CANCELLED").contains(status) && "MAINTENANCE".equals(a.getStatus())) a.setStatus("AVAILABLE");
        audit.log("MAINTENANCE_STATUS", "Asset", a.getId(), Map.of("maintenanceId", maintenanceId, "status", status));
        return m;
    }

    // ------------------------------------------------------------------ documents & blocks
    public record AssetDocRequest(@NotNull UUID documentId, @NotBlank String documentType, @Size(max = 60) String documentNumber,
                                  LocalDate issueDate, LocalDate expiryDate) {}

    @Transactional
    public AssetDocument linkDocument(UUID assetId, AssetDocRequest r) {
        get(assetId);
        documents.findById(r.documentId()).orElseThrow(() -> ApiException.notFound("Document"));
        AssetDocument d = new AssetDocument();
        d.setAssetId(assetId);
        d.setDocumentId(r.documentId());
        d.setDocumentType(r.documentType());
        d.setDocumentNumber(r.documentNumber());
        d.setIssueDate(r.issueDate());
        d.setExpiryDate(r.expiryDate());
        assetDocs.save(d);
        audit.log("ASSET_DOCUMENT_LINKED", "Asset", assetId, Map.of("documentId", r.documentId(), "type", r.documentType()));
        return d;
    }

    public record BlockRequest(@NotNull Instant start, @NotNull Instant end, @Min(1) Integer quantity, @NotBlank @Size(max = 255) String reason) {}

    /** Marks capacity unavailable (maintenance, holiday). Rejected by the DB capacity guard if it overlaps confirmed bookings. */
    @Transactional
    public Reservation block(UUID assetId, BlockRequest r) {
        Asset a = assets.lockAll(List.of(assetId)).stream().findFirst().orElseThrow(() -> ApiException.notFound("Asset"));
        if (!r.end().isAfter(r.start())) throw ApiException.badRequest("End must be after start");
        Reservation res = new Reservation();
        res.setAssetId(assetId);
        res.setStartTime(r.start());
        res.setEndTime(r.end());
        res.setQuantityReserved(r.quantity() == null ? a.getTotalQuantity() : r.quantity());
        res.setStatus("BLOCKED");
        res.setReason(r.reason());
        reservations.saveAndFlush(res);
        audit.log("ASSET_BLOCKED", "Asset", assetId, Map.of("start", r.start(), "end", r.end(), "reason", r.reason()));
        return res;
    }

    /** Utilisation over a period: reserved unit-hours / available unit-hours. */
    public Map<String, Object> utilization(UUID assetId, LocalDate from, LocalDate to) {
        Asset a = get(assetId);
        ZoneId z = props.zone();
        Instant s = from.atStartOfDay(z).toInstant(), e = to.plusDays(1).atStartOfDay(z).toInstant();
        long totalHours = ChronoUnit.HOURS.between(s, e) * a.getTotalQuantity();
        long used = 0;
        int bookings = 0;
        for (Reservation r : reservations.overlapping(List.of(assetId), s, e)) {
            if (!"RESERVED".equals(r.getStatus())) continue;
            Instant rs = r.getStartTime().isBefore(s) ? s : r.getStartTime();
            Instant re = r.getEndTime().isAfter(e) ? e : r.getEndTime();
            used += ChronoUnit.MINUTES.between(rs, re) * r.getQuantityReserved();
            bookings++;
        }
        BigDecimal pct = totalHours == 0 ? BigDecimal.ZERO : BigDecimal.valueOf(used).divide(BigDecimal.valueOf(totalHours * 60), 4, RoundingMode.HALF_UP)
                .multiply(BigDecimal.valueOf(100)).setScale(2, RoundingMode.HALF_UP);
        return Map.of("assetId", assetId, "assetName", a.getAssetName(), "from", from, "to", to, "bookings", bookings,
                "usedUnitHours", BigDecimal.valueOf(used).divide(BigDecimal.valueOf(60), 2, RoundingMode.HALF_UP),
                "availableUnitHours", totalHours, "utilizationPercent", pct);
    }
}
