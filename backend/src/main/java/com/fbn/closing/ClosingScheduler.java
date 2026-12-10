package com.fbn.closing;

import com.fbn.config.FbnProperties;
import com.fbn.security.SystemActor;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

import java.time.YearMonth;

@Component
public class ClosingScheduler {
    private static final Logger log = LoggerFactory.getLogger(ClosingScheduler.class);
    private final ClosingService closing;
    private final FbnProperties props;

    public ClosingScheduler(ClosingService closing, FbnProperties props) {
        this.closing = closing;
        this.props = props;
    }

    /** 1st day of every month at 18:00 IST: close the previous month. Safe to run more than once. */
    @Scheduled(cron = "${fbn.closing.cron}", zone = "Asia/Kolkata")
    public void monthly() {
        YearMonth previous = YearMonth.now(props.zone()).minusMonths(1);
        try {
            var r = SystemActor.run(() -> closing.close(previous, "SCHEDULER"));
            log.info("Scheduled closing for {}: {}", previous, r.alreadyClosed() ? "already closed (skipped)" : "completed");
        } catch (Exception e) {
            log.error("Scheduled monthly closing for {} failed", previous, e);
        }
    }
}
