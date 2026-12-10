package com.fbn.auth;

import com.fbn.user.RoleName;
import jakarta.validation.constraints.*;

import java.time.Instant;
import java.util.Set;
import java.util.UUID;

public final class AuthDtos {
    private AuthDtos() {}

    public static final String PASSWORD_RULE = "^(?=.*[A-Za-z])(?=.*\\d).{8,72}$";
    public static final String PASSWORD_MSG = "Password must be 8-72 characters and contain letters and numbers";

    public record SignupRequest(
            @NotBlank @Size(max = 150) String fullName,
            @NotBlank @Email @Size(max = 255) String email,
            @Pattern(regexp = "^[6-9]\\d{9}$", message = "Enter a valid 10-digit Indian mobile number") String phone,
            @NotBlank @Pattern(regexp = PASSWORD_RULE, message = PASSWORD_MSG) String password,
            @Size(max = 500) String address) {}

    public record LoginRequest(@NotBlank @Email String email, @NotBlank String password) {}
    public record RefreshRequest(@NotBlank String refreshToken) {}
    public record ForgotPasswordRequest(@NotBlank @Email String email) {}
    public record ResetPasswordRequest(@NotBlank String token,
                                       @NotBlank @Pattern(regexp = PASSWORD_RULE, message = PASSWORD_MSG) String newPassword) {}
    public record ChangePasswordRequest(@NotBlank String currentPassword,
                                        @NotBlank @Pattern(regexp = PASSWORD_RULE, message = PASSWORD_MSG) String newPassword) {}
    public record ActivateRequest(@NotBlank String token) {}
    public record UpdateProfileRequest(@NotBlank @Size(max = 150) String fullName,
                                       @Pattern(regexp = "^[6-9]\\d{9}$", message = "Enter a valid 10-digit Indian mobile number") String phone) {}

    public record UserView(UUID id, String fullName, String email, String phone, String status, Set<RoleName> roles,
                           Instant lastLoginAt, Instant createdAt, UUID shareholderId, UUID workerId, UUID customerId) {}

    public record TokenResponse(String accessToken, String refreshToken, long expiresIn, String tokenType, UserView user) {}

    public record SessionView(UUID id, Instant issuedAt, Instant expiresAt, String ipAddress, String userAgent) {}
    public record LoginHistoryView(Instant createdAt, boolean success, String failureReason, String ipAddress, String userAgent) {}
}
