package com.fbn.it;

import com.fbn.security.AuthUser;
import com.fbn.user.RoleName;
import com.fbn.user.User;
import com.fbn.user.UserRepository;
import com.fbn.user.UserRoleRepository;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.testcontainers.containers.PostgreSQLContainer;

import java.util.EnumSet;
import java.util.Set;
import java.util.UUID;
import java.util.function.Supplier;

/**
 * Real PostgreSQL 17 (Testcontainers) with all Flyway migrations and triggers, seeded through the application
 * workflows by DemoDataSeeder. One container is shared by every integration test class.
 */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
@ActiveProfiles("test")
public abstract class IntegrationTestBase {
    static final PostgreSQLContainer<?> POSTGRES = new PostgreSQLContainer<>("postgres:17-alpine")
            .withDatabaseName("fbn").withUsername("fbn").withPassword("fbn_test_password");

    static {
        POSTGRES.start();
    }

    @DynamicPropertySource
    static void datasource(DynamicPropertyRegistry r) {
        r.add("spring.datasource.url", POSTGRES::getJdbcUrl);
        r.add("spring.datasource.username", POSTGRES::getUsername);
        r.add("spring.datasource.password", POSTGRES::getPassword);
    }

    @Autowired protected UserRepository users;
    @Autowired protected UserRoleRepository userRoles;
    @Autowired protected JdbcTemplate jdbc;

    protected UUID userId(String demoLogin) {
        return users.findByEmailIgnoreCase(demoLogin + "@fbn-demo.local").map(User::getId).orElseThrow();
    }

    protected <T> T as(String demoLogin, Supplier<T> work) {
        UUID id = userId(demoLogin);
        User u = users.findById(id).orElseThrow();
        Set<RoleName> roles = EnumSet.noneOf(RoleName.class);
        roles.addAll(userRoles.findRoleNames(id));
        AuthUser p = new AuthUser(id, u.getEmail(), u.getFullName(), roles);
        var previous = SecurityContextHolder.getContext().getAuthentication();
        try {
            SecurityContextHolder.getContext().setAuthentication(new UsernamePasswordAuthenticationToken(p, null,
                    roles.stream().map(r -> new SimpleGrantedAuthority("ROLE_" + r.name())).toList()));
            return work.get();
        } finally {
            SecurityContextHolder.getContext().setAuthentication(previous);
        }
    }
}
