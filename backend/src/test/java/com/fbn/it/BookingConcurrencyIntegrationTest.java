package com.fbn.it;

import com.fbn.booking.BookingService;
import com.fbn.common.ApiException;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;

import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.*;
import java.util.concurrent.atomic.AtomicInteger;

import static org.assertj.core.api.Assertions.assertThat;

/** Ten customers race for the only tractor on the same day: exactly one booking may succeed. */
class BookingConcurrencyIntegrationTest extends IntegrationTestBase {
    @Autowired BookingService bookings;

    @Test
    void concurrentBookingsNeverOverbookAnAsset() throws Exception {
        UUID service = jdbc.queryForObject("SELECT id FROM services WHERE service_name = 'Tractor full-day hire (Demo)'", UUID.class);
        ZoneId ist = ZoneId.of("Asia/Kolkata");
        LocalDate day = LocalDate.now(ist).plusDays(60);
        Instant start = day.atTime(6, 0).atZone(ist).toInstant(), end = day.atTime(20, 0).atZone(ist).toInstant();

        int n = 10;
        ExecutorService pool = Executors.newFixedThreadPool(n);
        CountDownLatch go = new CountDownLatch(1);
        AtomicInteger ok = new AtomicInteger(), conflicts = new AtomicInteger();
        List<Future<?>> futures = new ArrayList<>();
        for (int i = 1; i <= n; i++) {
            String customer = "customer" + i;
            futures.add(pool.submit(() -> {
                go.await();
                try {
                    as(customer, () -> bookings.create(new BookingService.BookingRequest(null, start, end,
                            List.of(new BookingService.ItemRequest(service, 1)), "race", "field")));
                    ok.incrementAndGet();
                } catch (ApiException e) {
                    if (e.getMessage().contains("available")) conflicts.incrementAndGet();
                    else throw e;
                }
                return null;
            }));
        }
        go.countDown();
        for (Future<?> f : futures) f.get(60, TimeUnit.SECONDS);
        pool.shutdown();

        assertThat(ok.get()).isEqualTo(1);
        assertThat(conflicts.get()).isEqualTo(n - 1);
        Integer reserved = jdbc.queryForObject("""
                SELECT COALESCE(SUM(a.quantity_reserved), 0) FROM availability a JOIN assets s ON s.id = a.asset_id
                WHERE s.asset_name = 'Tractor 45 HP (Demo)' AND a.status = 'RESERVED' AND a.start_time < ? AND a.end_time > ?
                """, Integer.class, java.sql.Timestamp.from(end), java.sql.Timestamp.from(start));
        assertThat(reserved).isEqualTo(1);
    }
}
