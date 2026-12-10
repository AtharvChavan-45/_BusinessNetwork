package com.fbn.catalog;

import com.fbn.catalog.CatalogEntities.ServiceOffering;
import com.fbn.common.ApiException;
import com.fbn.common.Money;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.Duration;
import java.time.Instant;

/**
 * Server-side price calculation for every pricing model. The client never supplies prices.
 *
 *  HOURLY       rate × ceil(hours) × quantity
 *  HALF_DAY     rate × ceil(hours / 4) × quantity        (4-hour blocks)
 *  FULL_DAY     rate × ceil(hours / 24) × quantity
 *  PER_TRIP     rate × quantity (quantity = trips)
 *  PER_EVENT    rate × quantity (quantity = events / units for the event)
 *  PER_QUANTITY rate × quantity × ceil(hours / 24)       (e.g. ₹10 per chair per day)
 *  CUSTOM       quoted later by an administrator
 */
public final class PricingCalculator {
    private PricingCalculator() {}

    public record Price(String pricingType, BigDecimal unitPrice, BigDecimal billableUnits, int quantity, BigDecimal subtotal,
                        String explanation, boolean requiresQuote) {}

    public static Price price(ServiceOffering s, Instant start, Instant end, int quantity) {
        if (!end.isAfter(start)) throw ApiException.badRequest("End time must be after start time");
        if (quantity < s.getMinQuantity()) throw ApiException.badRequest("Minimum quantity for this service is " + s.getMinQuantity());
        long minutes = Duration.between(start, end).toMinutes();
        BigDecimal hours = BigDecimal.valueOf(minutes).divide(BigDecimal.valueOf(60), 4, RoundingMode.HALF_UP);
        BigDecimal q = BigDecimal.valueOf(quantity);
        return switch (s.getPricingType()) {
            case "HOURLY" -> {
                BigDecimal units = ceil(hours, 1);
                yield make(s, s.getHourlyRate(), units, quantity, "₹" + s.getHourlyRate() + "/hour × " + units.toPlainString() + " h × " + quantity + " " + s.getUnitLabel());
            }
            case "HALF_DAY" -> {
                BigDecimal units = ceil(hours, 4);
                yield make(s, s.getHalfDayRate(), units, quantity, "₹" + s.getHalfDayRate() + "/half-day × " + units.toPlainString() + " × " + quantity + " " + s.getUnitLabel());
            }
            case "FULL_DAY" -> {
                BigDecimal units = ceil(hours, 24);
                yield make(s, s.getFullDayRate(), units, quantity, "₹" + s.getFullDayRate() + "/day × " + units.toPlainString() + " day(s) × " + quantity + " " + s.getUnitLabel());
            }
            case "PER_TRIP" -> make(s, s.getTripRate(), BigDecimal.ONE, quantity, "₹" + s.getTripRate() + "/trip × " + quantity + " trip(s)");
            case "PER_EVENT" -> make(s, s.getEventRate(), BigDecimal.ONE, quantity, "₹" + s.getEventRate() + "/event × " + quantity);
            case "PER_QUANTITY" -> {
                BigDecimal days = ceil(hours, 24);
                yield make(s, s.getUnitRate(), days, quantity, "₹" + s.getUnitRate() + " per " + s.getUnitLabel() + " per day × " + quantity + " × " + days.toPlainString() + " day(s)");
            }
            case "CUSTOM" -> new Price("CUSTOM", Money.ZERO, BigDecimal.ONE, quantity, Money.ZERO,
                    "Custom pricing — the team will send you a quote" + (s.getCustomPricingNote() == null ? "" : ": " + s.getCustomPricingNote()), true);
            default -> throw new IllegalStateException("Unknown pricing type " + s.getPricingType());
        };
    }

    private static Price make(ServiceOffering s, BigDecimal rate, BigDecimal units, int quantity, String explanation) {
        BigDecimal subtotal = Money.round(rate.multiply(units).multiply(BigDecimal.valueOf(quantity)));
        return new Price(s.getPricingType(), Money.round(rate), units, quantity, subtotal, explanation, false);
    }

    /** Number of whole blocks of `blockHours` needed to cover `hours` (minimum 1). */
    static BigDecimal ceil(BigDecimal hours, int blockHours) {
        BigDecimal blocks = hours.divide(BigDecimal.valueOf(blockHours), 0, RoundingMode.CEILING);
        return blocks.max(BigDecimal.ONE);
    }

    /**
     * How many "sets" of the linked assets a booking line occupies. Trips are made one after another by the same
     * vehicle inside the booked window, so N trips need one set; for every other model the quantity is the number of
     * units used at the same time (e.g. 300 chairs, 2 generators).
     */
    public static int assetSets(com.fbn.catalog.CatalogEntities.ServiceOffering s, int quantity) {
        return "PER_TRIP".equals(s.getPricingType()) ? 1 : quantity;
    }
}
