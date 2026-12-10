package com.fbn.common;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;

/** All monetary arithmetic uses BigDecimal with 2 decimals, HALF_UP (never float/double). */
public final class Money {
    private Money() {}

    public static final BigDecimal ZERO = BigDecimal.ZERO.setScale(2);
    public static final BigDecimal HUNDRED = new BigDecimal("100");

    public static BigDecimal of(String v) { return new BigDecimal(v).setScale(2, RoundingMode.HALF_UP); }
    public static BigDecimal of(long v) { return BigDecimal.valueOf(v).setScale(2, RoundingMode.HALF_UP); }
    public static BigDecimal round(BigDecimal v) { return v == null ? ZERO : v.setScale(2, RoundingMode.HALF_UP); }
    public static BigDecimal nz(BigDecimal v) { return v == null ? ZERO : v; }

    public static BigDecimal percentOf(BigDecimal amount, BigDecimal percent) {
        return round(amount.multiply(percent).divide(HUNDRED, 10, RoundingMode.HALF_UP));
    }

    public static boolean positive(BigDecimal v) { return v != null && v.signum() > 0; }

    /**
     * Splits an amount proportionally to integer weights (e.g. share counts) so the parts sum EXACTLY to the
     * total, using the largest-remainder method on paise.
     */
    public static List<BigDecimal> allocate(BigDecimal total, List<Long> weights) {
        long totalWeight = weights.stream().mapToLong(Long::longValue).sum();
        if (totalWeight <= 0) throw new IllegalArgumentException("weights must sum to > 0");
        long paise = total.movePointRight(2).setScale(0, RoundingMode.HALF_UP).longValueExact();
        long[] base = new long[weights.size()];
        record Rem(int idx, BigDecimal rem) {}
        List<Rem> rems = new ArrayList<>();
        long allocated = 0;
        for (int i = 0; i < weights.size(); i++) {
            BigDecimal exact = BigDecimal.valueOf(paise).multiply(BigDecimal.valueOf(weights.get(i)))
                    .divide(BigDecimal.valueOf(totalWeight), 10, RoundingMode.DOWN);
            base[i] = exact.setScale(0, RoundingMode.DOWN).longValueExact();
            allocated += base[i];
            rems.add(new Rem(i, exact.subtract(BigDecimal.valueOf(base[i]))));
        }
        rems.sort(Comparator.comparing(Rem::rem).reversed().thenComparing(Rem::idx));
        for (int i = 0; i < paise - allocated; i++) base[rems.get(i).idx()]++;
        List<BigDecimal> out = new ArrayList<>();
        for (long b : base) out.add(BigDecimal.valueOf(b).movePointLeft(2).setScale(2));
        return out;
    }
}
