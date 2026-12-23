package com.paymentgateway.idempotentpaymentgateway;

import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

public class PaymentAttemptRequest {

    @NotNull(message = "Attempt status is required")
    private PaymentStatus status;

    @Pattern(
            regexp = "(?s).*\\S.*",
            message = "Failure reason must not be blank when provided"
    )
    @Size(max = 1000, message = "Failure reason must not exceed 1000 characters")
    private String failureReason;

    public PaymentStatus getStatus() {
        return status;
    }

    public void setStatus(PaymentStatus status) {
        this.status = status;
    }

    public String getFailureReason() {
        return failureReason;
    }

    public void setFailureReason(String failureReason) {
        this.failureReason = failureReason;
    }
}
