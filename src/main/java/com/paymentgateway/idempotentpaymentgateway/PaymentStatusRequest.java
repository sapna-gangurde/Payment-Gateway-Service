
package com.paymentgateway.idempotentpaymentgateway;

import jakarta.validation.constraints.NotNull;

public class PaymentStatusRequest {

    @NotNull(message = "Payment status is required")
    private PaymentStatus status;

    public PaymentStatus getStatus() {
        return status;
    }

    public void setStatus(PaymentStatus status) {
        this.status = status;
    }
}
