package com.fbn.booking;

import com.fbn.common.Hashing;
import com.fbn.config.FbnProperties;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.http.MediaType;
import org.springframework.web.client.RestClient;

import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;
import java.math.BigDecimal;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.util.Base64;
import java.util.HexFormat;
import java.util.Map;
import java.util.UUID;

@Configuration
public class PaymentGatewayConfig {
    private static final Logger log = LoggerFactory.getLogger(PaymentGatewayConfig.class);

    @Bean
    public PaymentGateway paymentGateway(FbnProperties props) {
        var p = props.payments();
        if ("razorpay".equalsIgnoreCase(p.gateway())) {
            if (p.razorpayKeyId() == null || p.razorpayKeyId().isBlank()) throw new IllegalStateException("RAZORPAY_KEY_ID / RAZORPAY_KEY_SECRET are required");
            log.info("Payment gateway: Razorpay");
            return new Razorpay(p.razorpayKeyId(), p.razorpayKeySecret());
        }
        log.warn("Payment gateway: SANDBOX (simulated — no real money moves). Set PAYMENT_GATEWAY=razorpay for live payments.");
        return new Sandbox();
    }

    static String hmac(String secret, String data) {
        try {
            Mac mac = Mac.getInstance("HmacSHA256");
            mac.init(new SecretKeySpec(secret.getBytes(StandardCharsets.UTF_8), "HmacSHA256"));
            return HexFormat.of().formatHex(mac.doFinal(data.getBytes(StandardCharsets.UTF_8)));
        } catch (Exception e) {
            throw new IllegalStateException(e);
        }
    }

    static boolean constantTimeEquals(String a, String b) {
        if (a == null || b == null) return false;
        return MessageDigest.isEqual(a.getBytes(StandardCharsets.UTF_8), b.getBytes(StandardCharsets.UTF_8));
    }

    /** Local simulator with the same signature contract as Razorpay. Clearly labelled as sandbox in the UI. */
    public static final class Sandbox implements PaymentGateway {
        private final String secret = Hashing.randomToken();

        public String name() { return "SANDBOX"; }

        public Order createOrder(String receipt, BigDecimal amount) {
            return new Order("sandbox_order_" + UUID.randomUUID().toString().replace("-", "").substring(0, 16), "sandbox",
                    amount.movePointRight(2).longValueExact(), "INR", true);
        }

        /** Simulates the customer completing checkout: returns (paymentId, signature). */
        public String[] simulateSuccess(String orderId) {
            String paymentId = "sandbox_pay_" + UUID.randomUUID().toString().replace("-", "").substring(0, 16);
            return new String[]{paymentId, hmac(secret, orderId + "|" + paymentId)};
        }

        public boolean verify(String orderId, String paymentId, String signature) {
            return constantTimeEquals(hmac(secret, orderId + "|" + paymentId), signature);
        }

        public String refund(String paymentId, BigDecimal amount) {
            return "sandbox_rfnd_" + UUID.randomUUID().toString().replace("-", "").substring(0, 16);
        }
    }

    /** Razorpay Orders / Payments API (https://razorpay.com/docs/api/). */
    public static final class Razorpay implements PaymentGateway {
        private final String keyId, secret;
        private final RestClient http;

        Razorpay(String keyId, String secret) {
            this.keyId = keyId;
            this.secret = secret;
            String basic = Base64.getEncoder().encodeToString((keyId + ":" + secret).getBytes(StandardCharsets.UTF_8));
            this.http = RestClient.builder().baseUrl("https://api.razorpay.com/v1").defaultHeader("Authorization", "Basic " + basic).build();
        }

        public String name() { return "RAZORPAY"; }

        @SuppressWarnings("unchecked")
        public Order createOrder(String receipt, BigDecimal amount) {
            long paise = amount.movePointRight(2).longValueExact();
            Map<String, Object> res = http.post().uri("/orders").contentType(MediaType.APPLICATION_JSON)
                    .body(Map.of("amount", paise, "currency", "INR", "receipt", receipt)).retrieve().body(Map.class);
            return new Order(String.valueOf(res.get("id")), keyId, paise, "INR", false);
        }

        public boolean verify(String orderId, String paymentId, String signature) {
            return constantTimeEquals(hmac(secret, orderId + "|" + paymentId), signature);
        }

        @SuppressWarnings("unchecked")
        public String refund(String paymentId, BigDecimal amount) {
            Map<String, Object> res = http.post().uri("/payments/{id}/refund", paymentId).contentType(MediaType.APPLICATION_JSON)
                    .body(Map.of("amount", amount.movePointRight(2).longValueExact())).retrieve().body(Map.class);
            return String.valueOf(res.get("id"));
        }
    }
}
