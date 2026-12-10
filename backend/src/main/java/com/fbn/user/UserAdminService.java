package com.fbn.user;

import com.fbn.audit.AuditService;
import com.fbn.auth.AuthDtos;
import com.fbn.auth.AuthService;
import com.fbn.auth.RefreshTokenRepository;
import com.fbn.common.ApiException;
import com.fbn.common.PageResponse;
import com.fbn.common.Pages;
import com.fbn.customer.CustomerRepository;
import com.fbn.customer.CustomerService;
import com.fbn.notification.NotificationService;
import com.fbn.notification.NotificationType;
import com.fbn.security.AuthUser;
import com.fbn.security.CurrentUser;
import jakarta.validation.constraints.*;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Instant;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

/**
 * Account administration. SHAREHOLDER and WORKER roles are NOT granted here: they come from the shareholder
 * register and worker onboarding workflows respectively, so a role can never exist without its legal/HR record.
 */
@Service
public class UserAdminService {
    private final UserRepository users;
    private final UserRoleRepository userRoles;
    private final AuthService auth;
    private final PasswordEncoder encoder;
    private final RefreshTokenRepository refreshTokens;
    private final AuditService audit;
    private final CustomerService customerService;
    private final CustomerRepository customerRepo;
    private final NotificationService notifications;

    public UserAdminService(UserRepository users, UserRoleRepository userRoles, AuthService auth, PasswordEncoder encoder,
                            RefreshTokenRepository refreshTokens, AuditService audit, CustomerService customerService,
                            CustomerRepository customerRepo, NotificationService notifications) {
        this.users = users;
        this.userRoles = userRoles;
        this.auth = auth;
        this.encoder = encoder;
        this.refreshTokens = refreshTokens;
        this.audit = audit;
        this.customerService = customerService;
        this.customerRepo = customerRepo;
        this.notifications = notifications;
    }

    public record CreateUserRequest(@NotBlank @Size(max = 150) String fullName, @NotBlank @Email String email,
                                    @Pattern(regexp = "^[6-9]\\d{9}$", message = "Enter a valid 10-digit Indian mobile number") String phone,
                                    @NotBlank @Pattern(regexp = AuthDtos.PASSWORD_RULE, message = AuthDtos.PASSWORD_MSG) String initialPassword,
                                    @NotEmpty Set<RoleName> roles) {}

    public record StatusRequest(@NotNull UserStatus status, @Size(max = 500) String reason) {}

    @Transactional
    public AuthDtos.UserView create(CreateUserRequest r) {
        AuthUser me = CurrentUser.get();
        r.roles().forEach(role -> checkCanGrant(me, role));
        if (users.findByEmailIgnoreCase(r.email()).isPresent()) throw ApiException.conflict("An account with this email already exists");
        if (r.phone() != null && users.existsByPhone(r.phone())) throw ApiException.conflict("An account with this phone number already exists");
        User u = new User();
        u.setFullName(r.fullName().trim());
        u.setEmail(r.email().trim().toLowerCase());
        u.setPhone(r.phone());
        u.setPasswordHash(encoder.encode(r.initialPassword()));
        u.setStatus(UserStatus.ACTIVE);
        users.save(u);
        for (RoleName role : r.roles()) grantInternal(u, role, me.id());
        audit.log("USER_CREATED", "User", u.getId(), Map.of("email", u.getEmail(), "roles", r.roles()));
        return auth.view(u);
    }

    @Transactional
    public AuthDtos.UserView grantRole(UUID userId, RoleName role) {
        AuthUser me = CurrentUser.get();
        checkCanGrant(me, role);
        User u = users.findById(userId).orElseThrow(() -> ApiException.notFound("User"));
        grantInternal(u, role, me.id());
        audit.log("ROLE_GRANTED", "User", userId, Map.of("role", role));
        notifications.notify(userId, NotificationType.ACCOUNT_UPDATE, "New access granted",
                "You now have access to the " + role.name().replace('_', ' ').toLowerCase() + " dashboard.", null);
        return auth.view(u);
    }

    @Transactional
    public AuthDtos.UserView revokeRole(UUID userId, RoleName role) {
        AuthUser me = CurrentUser.get();
        checkCanGrant(me, role);
        if (role == RoleName.SUPER_ADMIN && userRoles.countByRole_RoleName(RoleName.SUPER_ADMIN) <= 1
                && userRoles.existsByUserIdAndRole_RoleName(userId, RoleName.SUPER_ADMIN)) {
            throw ApiException.rule("The last super administrator cannot be removed");
        }
        User u = users.findById(userId).orElseThrow(() -> ApiException.notFound("User"));
        userRoles.deleteByUserIdAndRole_RoleName(userId, role);
        audit.log("ROLE_REVOKED", "User", userId, Map.of("role", role));
        return auth.view(u);
    }

    @Transactional
    public AuthDtos.UserView setStatus(UUID userId, StatusRequest r) {
        AuthUser me = CurrentUser.get();
        if (me.id().equals(userId)) throw ApiException.rule("You cannot change the status of your own account");
        User u = users.findById(userId).orElseThrow(() -> ApiException.notFound("User"));
        if (userRoles.existsByUserIdAndRole_RoleName(userId, RoleName.SUPER_ADMIN) && !me.has(RoleName.SUPER_ADMIN)) {
            throw ApiException.forbidden("Only a super administrator can change another administrator's status");
        }
        UserStatus before = u.getStatus();
        u.setStatus(r.status());
        u.setSuspensionReason(r.status() == UserStatus.ACTIVE ? null : r.reason());
        if (r.status() != UserStatus.ACTIVE) refreshTokens.revokeAllForUser(userId, Instant.now(), "ACCOUNT_" + r.status());
        audit.log("USER_STATUS_CHANGED", "User", userId, Map.of("status", before), Map.of("status", r.status(), "reason", String.valueOf(r.reason())));
        return auth.view(u);
    }

    @Transactional(readOnly = true)
    public PageResponse<AuthDtos.UserView> search(String q, UserStatus status, RoleName role, int page, int size) {
        var p = Pages.of(page, size, null, Set.of("createdAt", "fullName"), "createdAt");
        return PageResponse.of(users.search(q == null || q.isBlank() ? null : q, status, role, p), auth::view);
    }

    private void grantInternal(User u, RoleName role, UUID by) {
        auth.grant(u.getId(), role, by);
        if (role == RoleName.CUSTOMER && customerRepo.findByUserId(u.getId()).isEmpty()) {
            customerService.createForUser(u.getId(), u.getFullName(), u.getPhone(), u.getEmail(), null);
        }
    }

    private void checkCanGrant(AuthUser me, RoleName role) {
        switch (role) {
            case SHAREHOLDER -> throw ApiException.rule("Shareholder access is granted only by registering the person in the shareholder register");
            case WORKER -> throw ApiException.rule("Worker access is granted only through worker onboarding");
            case SUPER_ADMIN, ADMIN, ACCOUNTANT -> {
                if (!me.has(RoleName.SUPER_ADMIN)) throw ApiException.forbidden("Only a super administrator can grant " + role);
            }
            case CUSTOMER -> {
                if (!me.isAdmin()) throw ApiException.forbidden("Not permitted");
            }
        }
    }
}
