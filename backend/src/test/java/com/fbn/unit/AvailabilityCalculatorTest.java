package com.fbn.unit;

import com.fbn.catalog.AvailabilityCalculator;
import com.fbn.catalog.CatalogEntities.Reservation;
import org.junit.jupiter.api.Test;

import java.time.Instant;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

class AvailabilityCalculatorTest {
    private static Reservation r(int startHour, int endHour, int qty) {
        Reservation x = new Reservation();
        x.setStartTime(Instant.parse("2030-01-01T00:00:00Z").plusSeconds(startHour * 3600L));
        x.setEndTime(Instant.parse("2030-01-01T00:00:00Z").plusSeconds(endHour * 3600L));
        x.setQuantityReserved(qty);
        return x;
    }

    private static Instant h(int hour) { return Instant.parse("2030-01-01T00:00:00Z").plusSeconds(hour * 3600L); }

    @Test
    void peakIsMaximumConcurrentUsageNotSum() {
        // 200 chairs 08-12, 300 chairs 14-18: never overlap -> peak 300 within 08-18
        assertThat(AvailabilityCalculator.peakUsage(List.of(r(8, 12, 200), r(14, 18, 300)), h(8), h(18))).isEqualTo(300);
    }

    @Test
    void overlappingReservationsAdd() {
        assertThat(AvailabilityCalculator.peakUsage(List.of(r(8, 12, 200), r(10, 14, 300)), h(0), h(24))).isEqualTo(500);
    }

    @Test
    void backToBackReservationsDoNotOverlap() {
        assertThat(AvailabilityCalculator.peakUsage(List.of(r(8, 12, 1), r(12, 16, 1)), h(0), h(24))).isEqualTo(1);
    }

    @Test
    void reservationsOutsideWindowAreIgnored() {
        assertThat(AvailabilityCalculator.peakUsage(List.of(r(0, 6, 5)), h(6), h(12))).isZero();
    }
}
