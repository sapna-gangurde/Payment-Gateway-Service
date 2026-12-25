package com.paymentgateway.idempotentpaymentgateway;

import java.util.List;

import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Positive;
import jakarta.validation.constraints.Size;

import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.validation.annotation.Validated;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api")
@Validated
public class PaymentController {

    private final PaymentService paymentService;

    public PaymentController(PaymentService paymentService) {
        this.paymentService = paymentService;
    }

    // Health check
    @GetMapping("/hello")
    public String hello() {
        return "Payment Gateway API is Running!";
    }

    // Create payment
    @PostMapping("/payments")
    public Payment createPayment(
            @RequestHeader("Idempotency-Key")
            @NotBlank(message = "Idempotency-Key must not be blank")
            @Size(max = 255,
                    message = "Idempotency-Key must not exceed 255 characters")
            String idempotencyKey,
            @Valid @RequestBody PaymentRequest request,
            @AuthenticationPrincipal Jwt jwt) {

        return paymentService.createPayment(
                request,
                idempotencyKey,
                jwt.getSubject()
        );
    }

    @GetMapping("/payments")
    public List<Payment> getAllPayments(@AuthenticationPrincipal Jwt jwt) {

        return paymentService.getAllPayments(jwt.getSubject());
    }

    // Get payment by ID
    @GetMapping("/payments/{id}")
    public Payment getPaymentById(
            @PathVariable Long id,
            @AuthenticationPrincipal Jwt jwt) {

        return paymentService.getPaymentById(id, jwt.getSubject());
    }

    // Update payment status
    @PutMapping("/payments/{id}/status")
    public Payment updatePaymentStatus(
            @PathVariable Long id,
            @RequestHeader("Idempotency-Key")
            @NotBlank(message = "Idempotency-Key must not be blank")
            @Size(max = 255,
                    message = "Idempotency-Key must not exceed 255 characters")
            String idempotencyKey,
            @Valid @RequestBody PaymentStatusRequest request,
            @AuthenticationPrincipal Jwt jwt) {

        return paymentService.updatePaymentStatus(
                id,
                idempotencyKey,
                request.getStatus(),
                jwt.getSubject()
        );
    }

    @PostMapping("/payments/{id}/attempts")
    public ResponseEntity<PaymentAttemptResponse> recordPaymentAttempt(
            @PathVariable
            @Positive(message = "Payment ID must be positive")
            Long id,
            @RequestHeader("Idempotency-Key")
            @NotBlank(message = "Idempotency-Key must not be blank")
            @Size(max = 255,
                    message = "Idempotency-Key must not exceed 255 characters")
            String idempotencyKey,
            @Valid @RequestBody PaymentAttemptRequest request,
            @AuthenticationPrincipal Jwt jwt) {

        return attemptResponse(
                paymentService.recordPaymentAttempt(
                        id,
                        idempotencyKey,
                        request,
                        jwt.getSubject()
                )
        );
    }

    @GetMapping("/payments/{id}/attempts")
    public PaymentAttemptHistoryResponse getPaymentAttemptHistory(
            @PathVariable
            @Positive(message = "Payment ID must be positive")
            Long id,
            @AuthenticationPrincipal Jwt jwt) {

        return paymentService.getPaymentAttemptHistory(id, jwt.getSubject());
    }

    @PostMapping("/payments/{id}/process")
    public ResponseEntity<PaymentAttemptResponse> processPayment(
            @PathVariable
            @Positive(message = "Payment ID must be positive")
            Long id,
            @RequestHeader("Idempotency-Key")
            @NotBlank(message = "Idempotency-Key must not be blank")
            @Size(max = 255,
                    message = "Idempotency-Key must not exceed 255 characters")
            String idempotencyKey,
            @Valid @RequestBody PaymentProcessRequest request,
            @AuthenticationPrincipal Jwt jwt) {

        return attemptResponse(
                paymentService.processPayment(
                        id,
                        idempotencyKey,
                        request,
                        jwt.getSubject()
                )
        );
    }

    @PostMapping("/payments/{id}/retry")
    public ResponseEntity<PaymentAttemptResponse> retryPayment(
            @PathVariable
            @Positive(message = "Payment ID must be positive")
            Long id,
            @RequestHeader("Idempotency-Key")
            @NotBlank(message = "Idempotency-Key must not be blank")
            @Size(max = 255,
                    message = "Idempotency-Key must not exceed 255 characters")
            String idempotencyKey,
            @Valid @RequestBody PaymentProcessRequest request,
            @AuthenticationPrincipal Jwt jwt) {

        return attemptResponse(
                paymentService.retryPayment(
                        id,
                        idempotencyKey,
                        request,
                        jwt.getSubject()
                )
        );
    }

    private ResponseEntity<PaymentAttemptResponse> attemptResponse(
            PaymentAttemptOperationResult result) {

        HttpStatus responseStatus = result.replayed()
                ? HttpStatus.OK
                : HttpStatus.CREATED;
        return ResponseEntity.status(responseStatus).body(result.attempt());
    }
}
