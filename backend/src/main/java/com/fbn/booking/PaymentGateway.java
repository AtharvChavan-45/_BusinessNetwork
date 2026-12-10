package com.fbn.booking;

import java.math.BigDecimal;

/** Online payment gateway abstraction. */
public interface PaymentGateway {
    record Order(String orderId, String publicKey, long amountPaise, String currency, boolean sandbox) {}

    String name();
    Order createOrder(String receipt, BigDecimal amount);
    /** Verifies the gateway's signature over (orderId, paymentId). */
    boolean verify(String orderId, String paymentId, String signature);
    /** Initiates a refund at the gateway; returns the gateway refund reference. */
    String refund(String paymentId, BigDecimal amount);
}
