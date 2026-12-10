package com.fbn.config;

import org.springframework.boot.context.properties.ConfigurationProperties;

import java.time.ZoneId;
import java.util.List;
import java.util.UUID;

@ConfigurationProperties(prefix = "fbn")
public record FbnProperties(
        UUID companyId,
        String timezone,
        String frontendUrl,
        List<String> corsAllowedOrigins,
        boolean seedDemoData,
        Security security,
        RateLimit rateLimit,
        Storage storage,
        Payments payments,
        Notifications notifications,
        Blockchain blockchain,
        Closing closing) {

    public ZoneId zone() { return ZoneId.of(timezone); }

    public record Security(String jwtSecret, int accessTokenMinutes, int refreshTokenDays, String encryptionKey,
                           int maxFailedLogins, int lockoutMinutes, boolean requireEmailActivation) {}
    public record RateLimit(int authPerMinute, int apiPerMinute) {}
    public record Storage(String provider, String localDir, String minioEndpoint, String minioAccessKey,
                          String minioSecretKey, String bucket, String supabaseUrl, String supabaseServiceKey) {}
    public record Payments(String gateway, String razorpayKeyId, String razorpayKeySecret, String razorpayWebhookSecret) {}
    public record Notifications(boolean emailEnabled, String emailFrom, boolean smsEnabled, String smsWebhookUrl) {}
    public record Blockchain(String mode, String networkName, String channel, String chaincode, String mspId,
                             String peerEndpoint, String peerHostAlias, String tlsCertPath, String certPath,
                             String keyDir, long publishIntervalMs) {
        public boolean enabled() { return "fabric".equalsIgnoreCase(mode); }
    }
    public record Closing(String cron) {}
}
