package com.paymentgateway.idempotentpaymentgateway;

import java.util.List;

public record PaymentAttemptHistoryResponse(
        Long paymentId,
        List<PaymentAttemptResponse> attempts
) {
}
