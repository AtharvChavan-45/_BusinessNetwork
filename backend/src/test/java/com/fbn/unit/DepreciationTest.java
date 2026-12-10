package com.fbn.unit;

import com.fbn.asset.AssetService;
import com.fbn.catalog.CatalogEntities.Asset;
import org.junit.jupiter.api.Test;

import java.math.BigDecimal;
import java.time.LocalDate;

import static org.assertj.core.api.Assertions.assertThat;

class DepreciationTest {
    private static Asset tractor() {
        Asset a = new Asset();
        a.setPurchasePrice(new BigDecimal("360000.00"));
        a.setSalvageValue(new BigDecimal("36000.00"));
        a.setUsefulLifeMonths(120);
        a.setPurchaseDate(LocalDate.of(2030, 1, 15));
        return a;
    }

    @Test
    void straightLineMonthly() {
        assertThat(AssetService.monthlyDepreciation(tractor())).isEqualByComparingTo("2700.00");
    }

    @Test
    void accumulatedNeverExceedsDepreciableBase() {
        assertThat(AssetService.accumulatedDepreciation(tractor(), LocalDate.of(2050, 1, 1))).isEqualByComparingTo("324000.00");
    }

    @Test
    void nothingBeforePurchase() {
        assertThat(AssetService.accumulatedDepreciation(tractor(), LocalDate.of(2029, 12, 31))).isEqualByComparingTo("0");
    }
}
