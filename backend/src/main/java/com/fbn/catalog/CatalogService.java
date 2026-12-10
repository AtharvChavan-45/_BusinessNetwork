package com.fbn.catalog;

import com.fbn.audit.AuditService;
import com.fbn.business.BusinessRepositories.BusinessRepository;
import com.fbn.catalog.CatalogEntities.*;
import com.fbn.catalog.CatalogRepositories.*;
import com.fbn.common.ApiException;
import com.fbn.common.Money;
import com.fbn.config.FbnProperties;
import com.fbn.media.ImageService;
import jakarta.validation.Valid;
import jakarta.validation.constraints.*;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.time.*;
import java.util.*;

@Service
public class CatalogService {
    private final ServiceRepository services;
    private final ServiceAssetRepository serviceAssets;
    private final AssetRepository assets;
    private final ReservationRepository reservations;
    private final BusinessRepository businesses;
    private final AuditService audit;
    private final FbnProperties props;
    private final ImageService images;

    public CatalogService(ServiceRepository services, ServiceAssetRepository serviceAssets, AssetRepository assets,
                          ReservationRepository reservations, BusinessRepository businesses, AuditService audit, FbnProperties props,
                          ImageService images) {
        this.services = services;
        this.serviceAssets = serviceAssets;
        this.assets = assets;
        this.reservations = reservations;
        this.businesses = businesses;
        this.audit = audit;
        this.props = props;
        this.images = images;
    }

    public record AssetLink(@NotNull UUID assetId, @Min(1) int quantityRequired) {}

    public record ServiceRequest(@NotNull UUID businessId, @NotBlank @Size(max = 150) String serviceName, @Size(max = 5000) String description,
                                 @NotBlank String pricingType,
                                 @DecimalMin("0") BigDecimal hourlyRate, @DecimalMin("0") BigDecimal halfDayRate,
                                 @DecimalMin("0") BigDecimal fullDayRate, @DecimalMin("0") BigDecimal tripRate,
                                 @DecimalMin("0") BigDecimal eventRate, @DecimalMin("0") BigDecimal unitRate,
                                 @Size(max = 1000) String customPricingNote, @Min(1) Integer minQuantity, @Size(max = 30) String unitLabel,
                                 String status, List<@Valid AssetLink> assets) {}

    public record ServiceView(UUID id, UUID businessId, String businessName, String businessCategory, String serviceName, String description,
                              String pricingType, BigDecimal hourlyRate, BigDecimal halfDayRate, BigDecimal fullDayRate,
                              BigDecimal tripRate, BigDecimal eventRate, BigDecimal unitRate, String customPricingNote,
                              int minQuantity, String unitLabel, String status, String priceLabel, Integer maxBookableQuantity,
                              List<Map<String, Object>> assets, List<ImageService.ImageView> images) {}

    @Transactional
    public ServiceOffering save(UUID id, ServiceRequest r) {
        businesses.findById(r.businessId()).orElseThrow(() -> ApiException.notFound("Business"));
        if (!Set.of("HOURLY", "HALF_DAY", "FULL_DAY", "PER_TRIP", "PER_EVENT", "PER_QUANTITY", "CUSTOM").contains(r.pricingType())) {
            throw ApiException.badRequest("Invalid pricing type");
        }
        ServiceOffering s = id == null ? new ServiceOffering() : services.findById(id).orElseThrow(() -> ApiException.notFound("Service"));
        Map<String, Object> before = id == null ? null : Map.of("pricingType", s.getPricingType(), "rates", rates(s));
        s.setBusinessId(r.businessId());
        s.setServiceName(r.serviceName().trim());
        s.setDescription(r.description());
        s.setPricingType(r.pricingType());
        s.setHourlyRate(round(r.hourlyRate()));
        s.setHalfDayRate(round(r.halfDayRate()));
        s.setFullDayRate(round(r.fullDayRate()));
        s.setTripRate(round(r.tripRate()));
        s.setEventRate(round(r.eventRate()));
        s.setUnitRate(round(r.unitRate()));
        s.setCustomPricingNote(r.customPricingNote());
        s.setMinQuantity(r.minQuantity() == null ? 1 : r.minQuantity());
        s.setUnitLabel(r.unitLabel() == null || r.unitLabel().isBlank() ? "unit" : r.unitLabel());
        s.setStatus(r.status() == null ? "ACTIVE" : r.status());
        if (rateFor(s) == null && !"CUSTOM".equals(s.getPricingType())) throw ApiException.badRequest("Enter the rate for the selected pricing type");
        services.saveAndFlush(s);
        if (r.assets() != null) {
            serviceAssets.deleteByServiceId(s.getId());
            serviceAssets.flush();
            for (AssetLink l : r.assets()) {
                assets.findById(l.assetId()).orElseThrow(() -> ApiException.notFound("Asset"));
                ServiceAsset sa = new ServiceAsset();
                sa.setServiceId(s.getId());
                sa.setAssetId(l.assetId());
                sa.setQuantityRequired(l.quantityRequired());
                serviceAssets.save(sa);
            }
        }
        audit.log(id == null ? "SERVICE_CREATED" : "SERVICE_UPDATED", "Service", s.getId(), before,
                Map.of("name", s.getServiceName(), "pricingType", s.getPricingType(), "rates", rates(s)));
        return s;
    }

    private static BigDecimal round(BigDecimal v) { return v == null ? null : Money.round(v); }

    private static Map<String, String> rates(ServiceOffering s) {
        Map<String, String> m = new LinkedHashMap<>();
        m.put("hourly", String.valueOf(s.getHourlyRate()));
        m.put("halfDay", String.valueOf(s.getHalfDayRate()));
        m.put("fullDay", String.valueOf(s.getFullDayRate()));
        m.put("trip", String.valueOf(s.getTripRate()));
        m.put("event", String.valueOf(s.getEventRate()));
        m.put("unit", String.valueOf(s.getUnitRate()));
        return m;
    }

    static BigDecimal rateFor(ServiceOffering s) {
        return switch (s.getPricingType()) {
            case "HOURLY" -> s.getHourlyRate();
            case "HALF_DAY" -> s.getHalfDayRate();
            case "FULL_DAY" -> s.getFullDayRate();
            case "PER_TRIP" -> s.getTripRate();
            case "PER_EVENT" -> s.getEventRate();
            case "PER_QUANTITY" -> s.getUnitRate();
            default -> null;
        };
    }

    public ServiceView view(ServiceOffering s) {
        var b = businesses.findById(s.getBusinessId()).orElseThrow();
        List<Map<String, Object>> links = new ArrayList<>();
        Integer max = null;
        for (ServiceAsset sa : serviceAssets.findByServiceId(s.getId())) {
            Asset a = assets.findById(sa.getAssetId()).orElseThrow();
            links.add(Map.of("assetId", a.getId(), "assetName", a.getAssetName(), "quantityRequired", sa.getQuantityRequired(),
                    "totalQuantity", a.getTotalQuantity()));
            int units = a.getTotalQuantity() / sa.getQuantityRequired();
            max = max == null ? units : Math.min(max, units);
        }
        BigDecimal rate = rateFor(s);
        String label = switch (s.getPricingType()) {
            case "HOURLY" -> "₹" + rate + " / hour";
            case "HALF_DAY" -> "₹" + rate + " / half-day";
            case "FULL_DAY" -> "₹" + rate + " / day";
            case "PER_TRIP" -> "₹" + rate + " / trip";
            case "PER_EVENT" -> "₹" + rate + " / event";
            case "PER_QUANTITY" -> "₹" + rate + " / " + s.getUnitLabel() + " / day";
            default -> "Price on request";
        };
        return new ServiceView(s.getId(), s.getBusinessId(), b.getBusinessName(), b.getBusinessCategory(), s.getServiceName(),
                s.getDescription(), s.getPricingType(), s.getHourlyRate(), s.getHalfDayRate(), s.getFullDayRate(), s.getTripRate(),
                s.getEventRate(), s.getUnitRate(), s.getCustomPricingNote(), s.getMinQuantity(), s.getUnitLabel(), s.getStatus(),
                label, max, links, images.list(ImageService.SERVICE, s.getId()));
    }

    public ServiceOffering get(UUID id) {
        return services.findById(id).orElseThrow(() -> ApiException.notFound("Service"));
    }

    // ------------------------------------------------------------------ availability
    public record Availability(int available, Integer maximum, boolean unlimited) {}

    /** Units of a service bookable in [start, end). Computed from asset capacity minus peak reservations. */
    public Availability availability(UUID serviceId, Instant start, Instant end, UUID excludeBookingId) {
        List<ServiceAsset> links = serviceAssets.findByServiceId(serviceId);
        if (links.isEmpty()) return new Availability(Integer.MAX_VALUE, null, true);
        Map<UUID, Asset> byId = new HashMap<>();
        assets.findAllById(links.stream().map(ServiceAsset::getAssetId).toList()).forEach(a -> byId.put(a.getId(), a));
        List<Reservation> res = reservations.overlapping(byId.keySet(), start, end).stream()
                .filter(r -> excludeBookingId == null || !excludeBookingId.equals(r.getBookingId())).toList();
        int available = Integer.MAX_VALUE, maximum = Integer.MAX_VALUE;
        for (ServiceAsset sa : links) {
            Asset a = byId.get(sa.getAssetId());
            int capacity = "AVAILABLE".equals(a.getStatus()) ? a.getTotalQuantity() : 0;
            int peak = AvailabilityCalculator.peakUsage(res.stream().filter(r -> r.getAssetId().equals(a.getId())).toList(), start, end);
            available = Math.min(available, Math.max(0, capacity - peak) / sa.getQuantityRequired());
            maximum = Math.min(maximum, capacity / sa.getQuantityRequired());
        }
        return new Availability(available, maximum, false);
    }

    public record CalendarDay(LocalDate date, String status, int available, Integer maximum) {}

    /** GREEN available · YELLOW partially available · RED fully booked · GREY unavailable (past / blocked / no capacity). */
    public List<CalendarDay> calendar(UUID serviceId, YearMonth month) {
        get(serviceId);
        ZoneId zone = props.zone();
        LocalDate today = LocalDate.now(zone);
        List<CalendarDay> days = new ArrayList<>();
        for (int d = 1; d <= month.lengthOfMonth(); d++) {
            LocalDate date = month.atDay(d);
            Instant s = date.atStartOfDay(zone).toInstant(), e = date.plusDays(1).atStartOfDay(zone).toInstant();
            Availability a = availability(serviceId, s, e, null);
            String status;
            if (date.isBefore(today)) status = "GREY";
            else if (a.unlimited()) status = "GREEN";
            else if (a.maximum() == 0) status = "GREY";
            else if (a.available() == 0) status = "RED";
            else if (a.available() < a.maximum()) status = "YELLOW";
            else status = "GREEN";
            days.add(new CalendarDay(date, status, a.unlimited() ? -1 : a.available(), a.unlimited() ? null : a.maximum()));
        }
        return days;
    }
}
