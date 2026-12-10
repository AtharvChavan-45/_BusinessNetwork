package com.fbn.seed;

import com.fbn.auth.AuthDtos;
import com.fbn.auth.AuthService;
import com.fbn.user.*;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.context.event.ApplicationReadyEvent;
import org.springframework.context.event.EventListener;
import org.springframework.core.annotation.Order;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

/**
 * Creates the first SUPER_ADMIN from BOOTSTRAP_ADMIN_EMAIL / BOOTSTRAP_ADMIN_PASSWORD when no super admin exists.
 * Credentials come only from the environment (never hard-coded); the password should be changed after first login.
 */
@Component
public class AdminBootstrap {
    private static final Logger log = LoggerFactory.getLogger(AdminBootstrap.class);
    private final UserRepository users;
    private final UserRoleRepository userRoles;
    private final AuthService auth;
    private final PasswordEncoder encoder;
    private final String email, password, name;

    public AdminBootstrap(UserRepository users, UserRoleRepository userRoles, AuthService auth, PasswordEncoder encoder,
                          @Value("${BOOTSTRAP_ADMIN_EMAIL:}") String email, @Value("${BOOTSTRAP_ADMIN_PASSWORD:}") String password,
                          @Value("${BOOTSTRAP_ADMIN_NAME:Super Administrator}") String name) {
        this.users = users;
        this.userRoles = userRoles;
        this.auth = auth;
        this.encoder = encoder;
        this.email = email;
        this.password = password;
        this.name = name;
    }

    @EventListener(ApplicationReadyEvent.class)
    @Order(10)
    @Transactional
    public void bootstrap() {
        if (email.isBlank() || password.isBlank()) return;
        if (userRoles.countByRole_RoleName(RoleName.SUPER_ADMIN) > 0) return;
        if (!password.matches(AuthDtos.PASSWORD_RULE) || password.length() < 12)
            throw new IllegalStateException("BOOTSTRAP_ADMIN_PASSWORD must be at least 12 characters with letters and numbers");
        User u = users.findByEmailIgnoreCase(email).orElseGet(() -> {
            User n = new User();
            n.setFullName(name);
            n.setEmail(email.trim().toLowerCase());
            n.setPasswordHash(encoder.encode(password));
            n.setStatus(UserStatus.ACTIVE);
            return users.save(n);
        });
        auth.grant(u.getId(), RoleName.SUPER_ADMIN, null);
        log.warn("Bootstrap SUPER_ADMIN created for {} — change the password after first login and unset BOOTSTRAP_ADMIN_PASSWORD", u.getEmail());
    }
}
