package com.paymentgateway.idempotentpaymentgateway;

import java.time.Instant;

public record UserRegistrationResponse(
        Long id,
        String email,
        Instant createdAt
) {
}
