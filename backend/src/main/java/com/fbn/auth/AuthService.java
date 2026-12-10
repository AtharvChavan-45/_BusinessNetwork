package com.fbn.auth;

import com.fbn.audit.AuditService;
import com.fbn.auth.AuthDtos.*;
import com.fbn.common.ApiException;
import com.fbn.common.Hashing;
import com.fbn.common.RequestContext;
import com.fbn.config.FbnProperties;
import com.fbn.customer.CustomerService;
import com.fbn.notification.ExternalNotifier;
import com.fbn.security.JwtService;
import com.fbn.user.*;
import org.springframework.http.HttpStatus;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.EnumSet;
import java.util.Set;
import java.util.UUID;

@Service
public class AuthService {
    private final UserRepository users;
    private final RoleRepository roles;
    private final UserRoleRepository userRoles;
    private final RefreshTokenRepository refreshTokens;
    private final UserTokenRepository userTokens;
    private final LoginHistoryRepository loginHistory;
    private final PasswordEncoder encoder;
    private final JwtService jwt;
    private final FbnProperties props;
    private final CustomerService customers;
    private final ExternalNotifier notifier;
    private final AuditService audit;
    private final ProfileLinks links;
    // constant-time dummy hash so unknown emails take as long as wrong passwords (prevents user enumeration)
    private final String dummyHash;

    public AuthService(UserRepository users, RoleRepository roles, UserRoleRepository userRoles,
                       RefreshTokenRepository refreshTokens, UserTokenRepository userTokens,
                       LoginHistoryRepository loginHistory, PasswordEncoder encoder, JwtService jwt, FbnProperties props,
                       CustomerService customers, ExternalNotifier notifier, AuditService audit, ProfileLinks links) {
        this.users = users;
        this.roles = roles;
        this.userRoles = userRoles;
        this.refreshTokens = refreshTokens;
        this.userTokens = userTokens;
        this.loginHistory = loginHistory;
        this.encoder = encoder;
        this.jwt = jwt;
        this.props = props;
        this.customers = customers;
        this.notifier = notifier;
        this.audit = audit;
        this.links = links;
        this.dummyHash = encoder.encode("dummy-password-for-timing");
    }

    /** Public self-registration always creates a CUSTOMER account. Other roles are granted by administrators. */
    @Transactional
    public UserView signup(SignupRequest r) {
        if (users.findByEmailIgnoreCase(r.email()).isPresent()) throw ApiException.conflict("An account with this email already exists");
        if (r.phone() != null && users.existsByPhone(r.phone())) throw ApiException.conflict("An account with this phone number already exists");
        User u = new User();
        u.setFullName(r.fullName().trim());
        u.setEmail(r.email().trim().toLowerCase());
        u.setPhone(r.phone());
        u.setPasswordHash(encoder.encode(r.password()));
        boolean requireActivation = props.security().requireEmailActivation();
        u.setStatus(requireActivation ? UserStatus.PENDING_ACTIVATION : UserStatus.ACTIVE);
        users.save(u);
        grant(u.getId(), RoleName.CUSTOMER, null);
        customers.createForUser(u.getId(), u.getFullName(), u.getPhone(), u.getEmail(), r.address());
        if (requireActivation) {
            String token = issueUserToken(u.getId(), "ACTIVATION", 48 * 60);
            notifier.email(u.getEmail(), "Activate your Friends Business account",
                    "Open this link to activate your account: " + props.frontendUrl() + "/activate?token=" + token);
        }
        audit.log("USER_SIGNUP", "User", u.getId(), java.util.Map.of("email", u.getEmail()));
        return view(u);
    }

    @Transactional(noRollbackFor = ApiException.class)
    public TokenResponse login(LoginRequest r) {
        User u = users.findByEmailIgnoreCase(r.email().trim()).orElse(null);
        if (u == null) {
            encoder.matches(r.password(), dummyHash);
            recordLogin(null, r.email(), false, "UNKNOWN_EMAIL");
            throw invalidCredentials();
        }
        if (u.getLockedUntil() != null && u.getLockedUntil().isAfter(Instant.now())) {
            recordLogin(u.getId(), u.getEmail(), false, "LOCKED");
            throw new ApiException(HttpStatus.LOCKED, "ACCOUNT_LOCKED",
                    "Too many failed attempts. Try again after a few minutes or reset your password.");
        }
        if (!encoder.matches(r.password(), u.getPasswordHash())) {
            u.setFailedLoginAttempts(u.getFailedLoginAttempts() + 1);
            if (u.getFailedLoginAttempts() >= props.security().maxFailedLogins()) {
                u.setLockedUntil(Instant.now().plus(props.security().lockoutMinutes(), ChronoUnit.MINUTES));
                u.setFailedLoginAttempts(0);
            }
            recordLogin(u.getId(), u.getEmail(), false, "BAD_PASSWORD");
            throw invalidCredentials();
        }
        switch (u.getStatus()) {
            case PENDING_ACTIVATION -> {
                recordLogin(u.getId(), u.getEmail(), false, "NOT_ACTIVATED");
                throw new ApiException(HttpStatus.FORBIDDEN, "ACCOUNT_NOT_ACTIVATED", "Please activate your account first");
            }
            case SUSPENDED, DISABLED -> {
                recordLogin(u.getId(), u.getEmail(), false, "SUSPENDED");
                throw new ApiException(HttpStatus.FORBIDDEN, "ACCOUNT_SUSPENDED", "This account is suspended. Contact the administrator.");
            }
            default -> { }
        }
        u.setFailedLoginAttempts(0);
        u.setLockedUntil(null);
        u.setLastLoginAt(Instant.now());
        recordLogin(u.getId(), u.getEmail(), true, null);
        return tokens(u, UUID.randomUUID());
    }

    /** Refresh token rotation with reuse detection: presenting an already-rotated token revokes the whole family. */
    @Transactional(noRollbackFor = ApiException.class)
    public TokenResponse refresh(String rawToken) {
        RefreshToken t = refreshTokens.findByHashForUpdate(Hashing.sha256(rawToken))
                .orElseThrow(() -> ApiException.unauthorized("Invalid refresh token"));
        if (t.getRevokedAt() != null) {
            if (t.getReplacedBy() != null) {
                refreshTokens.revokeFamily(t.getFamilyId(), Instant.now(), "REUSE_DETECTED");
                audit.log("REFRESH_TOKEN_REUSE", "User", t.getUserId(), java.util.Map.of("family", t.getFamilyId()));
            }
            throw ApiException.unauthorized("Session expired. Please log in again.");
        }
        if (t.getExpiresAt().isBefore(Instant.now())) throw ApiException.unauthorized("Session expired. Please log in again.");
        User u = users.findById(t.getUserId()).orElseThrow(() -> ApiException.unauthorized("Invalid session"));
        if (u.getStatus() != UserStatus.ACTIVE) throw ApiException.unauthorized("Account is not active");
        TokenResponse resp = tokens(u, t.getFamilyId());
        RefreshToken next = refreshTokens.findByHashForUpdate(Hashing.sha256(resp.refreshToken())).orElseThrow();
        t.setRevokedAt(Instant.now());
        t.setRevokeReason("ROTATED");
        t.setReplacedBy(next.getId());
        return resp;
    }

    @Transactional
    public void logout(String rawToken) {
        if (rawToken == null) return;
        refreshTokens.findByHashForUpdate(Hashing.sha256(rawToken))
                .ifPresent(t -> refreshTokens.revokeFamily(t.getFamilyId(), Instant.now(), "LOGOUT"));
    }

    @Transactional
    public void forgotPassword(String email) {
        // Always respond identically whether or not the account exists.
        users.findByEmailIgnoreCase(email.trim()).filter(u -> u.getStatus() != UserStatus.DISABLED).ifPresent(u -> {
            String token = issueUserToken(u.getId(), "PASSWORD_RESET", 30);
            notifier.email(u.getEmail(), "Reset your Friends Business password",
                    "Open this link within 30 minutes to reset your password: " + props.frontendUrl() + "/reset-password?token=" + token);
            audit.log("PASSWORD_RESET_REQUESTED", "User", u.getId(), null);
        });
    }

    @Transactional
    public void resetPassword(ResetPasswordRequest r) {
        UserToken t = consume(r.token(), "PASSWORD_RESET");
        User u = users.findById(t.getUserId()).orElseThrow(() -> ApiException.badRequest("Invalid token"));
        u.setPasswordHash(encoder.encode(r.newPassword()));
        u.setFailedLoginAttempts(0);
        u.setLockedUntil(null);
        refreshTokens.revokeAllForUser(u.getId(), Instant.now(), "PASSWORD_RESET");
        audit.log("PASSWORD_RESET", "User", u.getId(), null);
    }

    @Transactional
    public void activate(String token) {
        UserToken t = consume(token, "ACTIVATION");
        User u = users.findById(t.getUserId()).orElseThrow(() -> ApiException.badRequest("Invalid token"));
        if (u.getStatus() == UserStatus.PENDING_ACTIVATION) u.setStatus(UserStatus.ACTIVE);
        audit.log("ACCOUNT_ACTIVATED", "User", u.getId(), null);
    }

    @Transactional
    public void changePassword(UUID userId, ChangePasswordRequest r) {
        User u = users.findById(userId).orElseThrow(() -> ApiException.notFound("User"));
        if (!encoder.matches(r.currentPassword(), u.getPasswordHash())) throw ApiException.badRequest("Current password is incorrect");
        u.setPasswordHash(encoder.encode(r.newPassword()));
        refreshTokens.revokeAllForUser(userId, Instant.now(), "PASSWORD_CHANGED");
        audit.log("PASSWORD_CHANGED", "User", userId, null);
    }

    @Transactional
    public UserView updateProfile(UUID userId, UpdateProfileRequest r) {
        User u = users.findById(userId).orElseThrow(() -> ApiException.notFound("User"));
        if (r.phone() != null && !r.phone().equals(u.getPhone()) && users.existsByPhone(r.phone())) {
            throw ApiException.conflict("An account with this phone number already exists");
        }
        var before = java.util.Map.of("fullName", u.getFullName(), "phone", String.valueOf(u.getPhone()));
        u.setFullName(r.fullName().trim());
        u.setPhone(r.phone());
        audit.log("PROFILE_UPDATED", "User", userId, before, java.util.Map.of("fullName", u.getFullName(), "phone", String.valueOf(u.getPhone())));
        return view(u);
    }

    @Transactional(readOnly = true)
    public UserView me(UUID userId) {
        return view(users.findById(userId).orElseThrow(() -> ApiException.notFound("User")));
    }

    public UserView view(User u) {
        Set<RoleName> rs = EnumSet.noneOf(RoleName.class);
        rs.addAll(userRoles.findRoleNames(u.getId()));
        var l = links.forUser(u.getId());
        return new UserView(u.getId(), u.getFullName(), u.getEmail(), u.getPhone(), u.getStatus().name(), rs,
                u.getLastLoginAt(), u.getCreatedAt(), l.shareholderId(), l.workerId(), l.customerId());
    }

    @Transactional
    public void grant(UUID userId, RoleName role, UUID by) {
        if (userRoles.existsByUserIdAndRole_RoleName(userId, role)) return;
        UserRole ur = new UserRole();
        ur.setUserId(userId);
        ur.setRole(roles.findByRoleName(role).orElseThrow());
        ur.setAssignedBy(by);
        userRoles.save(ur);
    }

    private TokenResponse tokens(User u, UUID familyId) {
        String access = jwt.issueAccessToken(u.getId(), u.getEmail());
        String raw = Hashing.randomToken();
        RefreshToken rt = new RefreshToken();
        rt.setUserId(u.getId());
        rt.setTokenHash(Hashing.sha256(raw));
        rt.setFamilyId(familyId);
        rt.setIssuedAt(Instant.now());
        rt.setExpiresAt(Instant.now().plus(props.security().refreshTokenDays(), ChronoUnit.DAYS));
        rt.setIpAddress(RequestContext.clientIp());
        rt.setUserAgent(RequestContext.userAgent());
        refreshTokens.saveAndFlush(rt);
        return new TokenResponse(access, raw, jwt.accessTokenSeconds(), "Bearer", view(u));
    }

    private String issueUserToken(UUID userId, String purpose, int minutes) {
        String raw = Hashing.randomToken();
        UserToken t = new UserToken();
        t.setUserId(userId);
        t.setTokenHash(Hashing.sha256(raw));
        t.setPurpose(purpose);
        t.setExpiresAt(Instant.now().plus(minutes, ChronoUnit.MINUTES));
        userTokens.save(t);
        return raw;
    }

    private UserToken consume(String raw, String purpose) {
        UserToken t = userTokens.findByTokenHashAndPurpose(Hashing.sha256(raw), purpose)
                .orElseThrow(() -> ApiException.badRequest("This link is invalid or has expired"));
        if (t.getUsedAt() != null || t.getExpiresAt().isBefore(Instant.now())) {
            throw ApiException.badRequest("This link is invalid or has expired");
        }
        t.setUsedAt(Instant.now());
        return t;
    }

    @Transactional(propagation = Propagation.REQUIRES_NEW)
    public void recordLogin(UUID userId, String email, boolean success, String reason) {
        LoginHistory h = new LoginHistory();
        h.setUserId(userId);
        h.setEmail(email == null ? "" : email.substring(0, Math.min(email.length(), 255)));
        h.setSuccess(success);
        h.setFailureReason(reason);
        h.setIpAddress(RequestContext.clientIp());
        h.setUserAgent(RequestContext.userAgent());
        loginHistory.save(h);
    }

    private ApiException invalidCredentials() {
        return new ApiException(HttpStatus.UNAUTHORIZED, "INVALID_CREDENTIALS", "Invalid email or password");
    }
}
