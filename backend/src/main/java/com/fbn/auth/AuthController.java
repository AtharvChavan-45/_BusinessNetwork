package com.fbn.auth;

import com.fbn.auth.AuthDtos.*;
import com.fbn.common.PageResponse;
import com.fbn.common.Pages;
import com.fbn.security.CurrentUser;
import jakarta.validation.Valid;
import org.springframework.http.HttpStatus;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.bind.annotation.*;

import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

@RestController
@RequestMapping("/api/auth")
public class AuthController {
    private final AuthService auth;
    private final RefreshTokenRepository refreshTokens;
    private final LoginHistoryRepository history;

    public AuthController(AuthService auth, RefreshTokenRepository refreshTokens, LoginHistoryRepository history) {
        this.auth = auth;
        this.refreshTokens = refreshTokens;
        this.history = history;
    }

    @PostMapping("/signup")
    @ResponseStatus(HttpStatus.CREATED)
    public UserView signup(@Valid @RequestBody SignupRequest r) { return auth.signup(r); }

    @PostMapping("/login")
    public TokenResponse login(@Valid @RequestBody LoginRequest r) { return auth.login(r); }

    @PostMapping("/refresh")
    public TokenResponse refresh(@Valid @RequestBody RefreshRequest r) { return auth.refresh(r.refreshToken()); }

    @PostMapping("/logout")
    public Map<String, String> logout(@RequestBody(required = false) RefreshRequest r) {
        auth.logout(r == null ? null : r.refreshToken());
        return Map.of("status", "logged_out");
    }

    @PostMapping("/forgot-password")
    public Map<String, String> forgot(@Valid @RequestBody ForgotPasswordRequest r) {
        auth.forgotPassword(r.email());
        return Map.of("message", "If an account exists for this email, a reset link has been sent.");
    }

    @PostMapping("/reset-password")
    public Map<String, String> reset(@Valid @RequestBody ResetPasswordRequest r) {
        auth.resetPassword(r);
        return Map.of("message", "Password updated. Please log in.");
    }

    @PostMapping("/activate")
    public Map<String, String> activate(@Valid @RequestBody ActivateRequest r) {
        auth.activate(r.token());
        return Map.of("message", "Account activated. You can now log in.");
    }

    @GetMapping("/me")
    public UserView me() { return auth.me(CurrentUser.get().id()); }

    @PutMapping("/me")
    public UserView updateMe(@Valid @RequestBody UpdateProfileRequest r) { return auth.updateProfile(CurrentUser.get().id(), r); }

    @PostMapping("/change-password")
    public Map<String, String> changePassword(@Valid @RequestBody ChangePasswordRequest r) {
        auth.changePassword(CurrentUser.get().id(), r);
        return Map.of("message", "Password changed. Other sessions have been signed out.");
    }

    @GetMapping("/sessions")
    public List<SessionView> sessions() {
        return refreshTokens.findActive(CurrentUser.get().id(), Instant.now()).stream()
                .map(t -> new SessionView(t.getId(), t.getIssuedAt(), t.getExpiresAt(), t.getIpAddress(), t.getUserAgent())).toList();
    }

    @DeleteMapping("/sessions/{id}")
    @Transactional
    public void revokeSession(@PathVariable UUID id) {
        refreshTokens.findById(id).filter(t -> t.getUserId().equals(CurrentUser.get().id()))
                .ifPresent(t -> refreshTokens.revokeFamily(t.getFamilyId(), Instant.now(), "USER_REVOKED"));
    }

    @GetMapping("/login-history")
    public PageResponse<LoginHistoryView> loginHistory(@RequestParam(defaultValue = "0") int page, @RequestParam(defaultValue = "20") int size) {
        return PageResponse.of(history.findByUserId(CurrentUser.get().id(), Pages.of(page, size, null, Set.of("createdAt"), "createdAt")),
                h -> new LoginHistoryView(h.getCreatedAt(), h.isSuccess(), h.getFailureReason(), h.getIpAddress(), h.getUserAgent()));
    }
}
