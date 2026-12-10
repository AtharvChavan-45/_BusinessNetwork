package com.fbn.unit;

import com.fbn.catalog.CatalogEntities.ServiceOffering;
import com.fbn.catalog.PricingCalculator;
import com.fbn.common.ApiException;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

import java.math.BigDecimal;
import java.time.Duration;
import java.time.Instant;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class PricingCalculatorTest {
    private static final Instant T0 = Instant.parse("2030-01-01T04:00:00Z");

    private static ServiceOffering svc(String type) {
        ServiceOffering s = new ServiceOffering();
        s.setPricingType(type);
        s.setHourlyRate(new BigDecimal("900"));
        s.setHalfDayRate(new BigDecimal("3000"));
        s.setFullDayRate(new BigDecimal("6500"));
        s.setTripRate(new BigDecimal("800"));
        s.setEventRate(new BigDecimal("25000"));
        s.setUnitRate(new BigDecimal("15"));
        s.setMinQuantity(1);
        s.setUnitLabel("unit");
        return s;
    }

    @ParameterizedTest(name = "{0} for {1} minutes x{2} = {3}")
    @CsvSource({
            "HOURLY,     150, 1,   2700.00",   // 2.5 h -> 3 billable hours x 900
            "HOURLY,     60,  2,   1800.00",
            "HALF_DAY,   240, 1,   3000.00",
            "HALF_DAY,   300, 1,   6000.00",   // 5 h -> two 4-hour blocks
            "FULL_DAY,   600, 1,   6500.00",
            "FULL_DAY,   1500,1,   13000.00",  // 25 h -> 2 days
            "PER_TRIP,   120, 3,   2400.00",
            "PER_EVENT,  480, 1,   25000.00",
            "PER_QUANTITY,720,300, 4500.00",   // 300 chairs x 1 day
            "PER_QUANTITY,1500,100,3000.00"    // 100 chairs x 2 days
    })
    void pricesEveryModelServerSide(String type, long minutes, int qty, String expected) {
        var p = PricingCalculator.price(svc(type), T0, T0.plus(Duration.ofMinutes(minutes)), qty);
        assertThat(p.subtotal()).isEqualByComparingTo(expected);
        assertThat(p.requiresQuote()).isFalse();
    }

    @Test
    void customPricingRequiresQuote() {
        var p = PricingCalculator.price(svc("CUSTOM"), T0, T0.plusSeconds(3600), 1);
        assertThat(p.requiresQuote()).isTrue();
        assertThat(p.subtotal()).isEqualByComparingTo("0");
    }

    @Test
    void enforcesMinimumQuantity() {
        ServiceOffering s = svc("PER_QUANTITY");
        s.setMinQuantity(50);
        assertThatThrownBy(() -> PricingCalculator.price(s, T0, T0.plusSeconds(3600), 10)).isInstanceOf(ApiException.class);
    }

    @Test
    void rejectsInvertedWindow() {
        assertThatThrownBy(() -> PricingCalculator.price(svc("HOURLY"), T0, T0, 1)).isInstanceOf(ApiException.class);
    }

    @Test
    void tripsUseOneSetOfAssetsOtherModelsScaleWithQuantity() {
        assertThat(PricingCalculator.assetSets(svc("PER_TRIP"), 5)).isEqualTo(1);
        assertThat(PricingCalculator.assetSets(svc("PER_QUANTITY"), 300)).isEqualTo(300);
        assertThat(PricingCalculator.assetSets(svc("HOURLY"), 2)).isEqualTo(2);
    }
}
