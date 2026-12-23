package com.paymentgateway.idempotentpaymentgateway;

public record LoginResponse(
        String accessToken,
        String tokenType,
        long expiresIn
) {
}
