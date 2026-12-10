package com.fbn.catalog;

import com.fbn.catalog.CatalogEntities.Reservation;

import java.time.Instant;
import java.util.*;

/** Sweep-line peak usage of an asset within a time window. */
public final class AvailabilityCalculator {
    private AvailabilityCalculator() {}

    public static int peakUsage(List<Reservation> reservations, Instant windowStart, Instant windowEnd) {
        TreeMap<Instant, Integer> deltas = new TreeMap<>();
        for (Reservation r : reservations) {
            Instant s = r.getStartTime().isBefore(windowStart) ? windowStart : r.getStartTime();
            Instant e = r.getEndTime().isAfter(windowEnd) ? windowEnd : r.getEndTime();
            if (!s.isBefore(e)) continue;
            deltas.merge(s, r.getQuantityReserved(), Integer::sum);
            deltas.merge(e, -r.getQuantityReserved(), Integer::sum);
        }
        int cur = 0, peak = 0;
        for (int d : deltas.values()) {
            cur += d;
            peak = Math.max(peak, cur);
        }
        return peak;
    }
}
