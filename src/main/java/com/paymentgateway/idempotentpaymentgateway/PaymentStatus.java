package com.paymentgateway.idempotentpaymentgateway;

public enum PaymentStatus {
    PENDING,
    SUCCESS,
    FAILED,
    TIMEOUT
}