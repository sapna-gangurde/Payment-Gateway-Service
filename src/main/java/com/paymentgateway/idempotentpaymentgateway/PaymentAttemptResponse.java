package com.paymentgateway.idempotentpaymentgateway;

import java.time.Instant;

public record PaymentAttemptResponse(
        Long id,
        Long paymentId,
        long attemptNumber,
        PaymentStatus status,
        String failureReason,
        Instant createdAt
) {
}
