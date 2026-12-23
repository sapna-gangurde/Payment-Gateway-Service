package com.paymentgateway.idempotentpaymentgateway;

import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

public class PaymentProcessRequest {

    @NotNull(message = "Payment outcome is required")
    private PaymentStatus outcome;

    @Pattern(
            regexp = "(?s).*\\S.*",
            message = "Failure reason must not be blank when provided"
    )
    @Size(max = 1000, message = "Failure reason must not exceed 1000 characters")
    private String failureReason;

    public PaymentStatus getOutcome() {
        return outcome;
    }

    public void setOutcome(PaymentStatus outcome) {
        this.outcome = outcome;
    }

    public String getFailureReason() {
        return failureReason;
    }

    public void setFailureReason(String failureReason) {
        this.failureReason = failureReason;
    }
}
