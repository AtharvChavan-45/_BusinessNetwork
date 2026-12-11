package com.fbn.seed;

import com.fbn.auth.AuthDtos;
import com.fbn.auth.RefreshTokenRepository;
import com.fbn.config.FbnProperties;
import com.fbn.user.UserRepository;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.context.event.ApplicationReadyEvent;
import org.springframework.context.event.EventListener;
import org.springframework.core.annotation.Order;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Component;
import org.springframework.transaction.support.TransactionTemplate;

import java.time.Instant;

/**
 * Private password for the FICTIONAL demo accounts on a public deployment.
 *
 * Locally the demo accounts use DemoDataSeeder.PASSWORD so tests and quick logins work. On a public server, set
 * DEMO_PASSWORD (a secret, e.g. on Render): at every start-up, any demo account whose password differs is switched
 * to it and its existing sessions are signed out. The public demo password from the source code then stops working.
 * Only accounts ending in "@fbn-demo.local" are touched, and only while demo seeding is enabled.
 */
@Component
public class DemoPassword {
    private static final Logger log = LoggerFactory.getLogger(DemoPassword.class);

    private final FbnProperties props;
    private final UserRepository users;
    private final RefreshTokenRepository refreshTokens;
    private final PasswordEncoder encoder;
    private final TransactionTemplate tx;
    private final String demoPassword;

    public DemoPassword(FbnProperties props, UserRepository users, RefreshTokenRepository refreshTokens, PasswordEncoder encoder,
                        TransactionTemplate tx, @Value("${DEMO_PASSWORD:}") String demoPassword) {
        this.props = props;
        this.users = users;
        this.refreshTokens = refreshTokens;
        this.encoder = encoder;
        this.tx = tx;
        this.demoPassword = demoPassword == null ? "" : demoPassword.trim();
    }

    @EventListener(ApplicationReadyEvent.class)
    @Order(150) // after DemoDataSeeder (100)
    public void onReady() {
        if (!props.seedDemoData() || demoPassword.isEmpty()) return;
        if (!demoPassword.matches(AuthDtos.PASSWORD_RULE)) {
            log.error("DEMO_PASSWORD ignored: {}", AuthDtos.PASSWORD_MSG);
            return;
        }
        Integer changed = tx.execute(s -> {
            int n = 0;
            for (var u : users.findByEmailEndingWithIgnoreCase(DemoDataSeeder.DOMAIN)) {
                if (u.getPasswordHash() != null && encoder.matches(demoPassword, u.getPasswordHash())) continue;
                u.setPasswordHash(encoder.encode(demoPassword));
                users.save(u);
                refreshTokens.revokeAllForUser(u.getId(), Instant.now(), "DEMO_PASSWORD_CHANGED");
                n++;
            }
            return n;
        });
        if (changed != null && changed > 0) log.info("Demo accounts switched to the private DEMO_PASSWORD: {}", changed);
    }
}
