package com.paymentgateway.idempotentpaymentgateway;

public record PaymentAttemptOperationResult(
        PaymentAttemptResponse attempt,
        boolean replayed
) {
}
