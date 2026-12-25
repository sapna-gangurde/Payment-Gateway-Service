
package com.paymentgateway.idempotentpaymentgateway;

import java.time.Instant;
import java.util.List;
import java.util.Objects;

import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

@Service
public class PaymentService {

    private final PaymentRepository paymentRepository;
    private final PaymentAttemptRepository paymentAttemptRepository;
    private final PaymentRetryProperties paymentRetryProperties;
    private final UserRepository userRepository;

    public PaymentService(
            PaymentRepository paymentRepository,
            PaymentAttemptRepository paymentAttemptRepository,
            PaymentRetryProperties paymentRetryProperties,
            UserRepository userRepository) {
        this.paymentRepository = paymentRepository;
        this.paymentAttemptRepository = paymentAttemptRepository;
        this.paymentRetryProperties = paymentRetryProperties;
        this.userRepository = userRepository;
    }

    // Create payment with idempotency handling
    public Payment createPayment(
            PaymentRequest request,
            String idempotencyKey,
            String ownerEmail) {

        User owner = findOwner(ownerEmail);
        var existingPayment = paymentRepository
                .findByIdempotencyKeyAndOwner_Email(idempotencyKey, ownerEmail);

        if (existingPayment.isPresent()) {

            Payment payment = existingPayment.get();

            if (matchesRequest(payment, request)) {
                return payment;
            }

            throw conflict();
        }

        Payment payment = new Payment();

        payment.setAmount(request.getAmount());
        payment.setCurrency(request.getCurrency());
        payment.setStatus(PaymentStatus.PENDING);
        payment.setIdempotencyKey(idempotencyKey);
        payment.setOwner(owner);

        try {
            return paymentRepository.saveAndFlush(payment);

        } catch (DataIntegrityViolationException exception) {

            var concurrentPayment = paymentRepository
                    .findByIdempotencyKeyAndOwner_Email(
                            idempotencyKey,
                            ownerEmail
                    );

            if (concurrentPayment.isPresent()) {
                Payment existing = concurrentPayment.get();

                if (matchesRequest(existing, request)) {
                    return existing;
                }

                throw conflict();
            }

            if (paymentRepository.existsByIdempotencyKey(idempotencyKey)) {
                throw conflict();
            }

            throw exception;
        }
    }

    // Update payment status
    @Transactional
    public Payment updatePaymentStatus(
            Long id,
            String idempotencyKey,
            PaymentStatus newStatus,
            String ownerEmail) {

        executeAttempt(
                id,
                idempotencyKey,
                PaymentOperation.PROCESS,
                newStatus,
                null,
                ownerEmail
        );
        return paymentRepository.findByIdAndOwner_Email(id, ownerEmail)
                .orElseThrow(() -> paymentNotFound(id));
    }

    // Retrieve payment by ID
    public Payment getPaymentById(Long id, String ownerEmail) {

        return paymentRepository.findByIdAndOwner_Email(id, ownerEmail)
                .orElseThrow(() -> new ResponseStatusException(
                        HttpStatus.NOT_FOUND,
                        "Payment not found with ID: " + id
                ));
    }

    @Transactional(readOnly = true)
    public List<Payment> getAllPayments(String ownerEmail) {

        return paymentRepository.findAllByOwner_Email(ownerEmail);
    }

    @Transactional
    public PaymentAttemptOperationResult recordPaymentAttempt(
            Long paymentId,
            String idempotencyKey,
            PaymentAttemptRequest request,
            String ownerEmail) {

        return executeAttempt(
                paymentId,
                idempotencyKey,
                PaymentOperation.PROCESS,
                request.getStatus(),
                request.getFailureReason(),
                ownerEmail
        );
    }

    @Transactional
    public PaymentAttemptOperationResult processPayment(
            Long paymentId,
            String idempotencyKey,
            PaymentProcessRequest request,
            String ownerEmail) {

        return executeAttempt(
                paymentId,
                idempotencyKey,
                PaymentOperation.PROCESS,
                request.getOutcome(),
                request.getFailureReason(),
                ownerEmail
        );
    }

    @Transactional
    public PaymentAttemptOperationResult retryPayment(
            Long paymentId,
            String idempotencyKey,
            PaymentProcessRequest request,
            String ownerEmail) {

        return executeAttempt(
                paymentId,
                idempotencyKey,
                PaymentOperation.RETRY,
                request.getOutcome(),
                request.getFailureReason(),
                ownerEmail
        );
    }

    @Transactional(readOnly = true)
    public PaymentAttemptHistoryResponse getPaymentAttemptHistory(
            Long paymentId,
            String ownerEmail) {

        paymentRepository.findByIdAndOwner_Email(paymentId, ownerEmail)
                .orElseThrow(() -> new ResponseStatusException(
                        HttpStatus.NOT_FOUND,
                        "Payment not found with ID: " + paymentId
                ));

        List<PaymentAttemptResponse> attempts = paymentAttemptRepository
                .findAllByPayment_IdOrderByAttemptNumberAsc(paymentId)
                .stream()
                .map(this::toAttemptResponse)
                .toList();

        return new PaymentAttemptHistoryResponse(paymentId, attempts);
    }

    private User findOwner(String ownerEmail) {
        return userRepository.findByEmail(ownerEmail)
                .orElseThrow(() -> new ResponseStatusException(
                        HttpStatus.NOT_FOUND,
                        "User not found"
                ));
    }

    private PaymentAttemptResponse toAttemptResponse(PaymentAttempt attempt) {
        return new PaymentAttemptResponse(
                attempt.getId(),
                attempt.getPayment().getId(),
                attempt.getAttemptNumber(),
                attempt.getStatus(),
                attempt.getFailureReason(),
                attempt.getCreatedAt()
        );
    }

    private Payment findPaymentForUpdate(Long paymentId, String ownerEmail) {
        return paymentRepository.findByIdForUpdateAndOwner_Email(
                        paymentId,
                        ownerEmail
                )
                .orElseThrow(() -> new ResponseStatusException(
                        HttpStatus.NOT_FOUND,
                        "Payment not found with ID: " + paymentId
                ));
    }

    private PaymentAttemptOperationResult executeAttempt(
            Long paymentId,
            String idempotencyKey,
            PaymentOperation operation,
            PaymentStatus outcome,
            String failureReason,
            String ownerEmail) {

        Payment payment = findPaymentForUpdate(paymentId, ownerEmail);
        var existingAttempt = paymentAttemptRepository
                .findByPayment_IdAndIdempotencyKey(paymentId, idempotencyKey);
        if (existingAttempt.isPresent()) {
            PaymentAttempt existing = existingAttempt.get();
            if (matchesProcessingRequest(
                    existing,
                    operation,
                    outcome,
                    failureReason)) {
                return new PaymentAttemptOperationResult(
                        toAttemptResponse(existing),
                        true
                );
            }
            throw processingConflict();
        }

        validateOutcome(outcome);
        validateTransition(payment.getStatus(), operation);

        long attemptCount =
                paymentAttemptRepository.countByPayment_Id(payment.getId());
        if (attemptCount >= paymentRetryProperties.getMaxAttempts()) {
            throw new ResponseStatusException(
                    HttpStatus.CONFLICT,
                    "Payment has reached the maximum of "
                            + paymentRetryProperties.getMaxAttempts()
                            + " total attempts"
            );
        }

        Long lastAttemptNumber = paymentAttemptRepository
                .findMaxAttemptNumberByPaymentId(payment.getId());
        if (lastAttemptNumber != null && lastAttemptNumber == Long.MAX_VALUE) {
            throw new ResponseStatusException(
                    HttpStatus.CONFLICT,
                    "Payment has reached the maximum number of attempts"
            );
        }

        PaymentAttempt attempt = new PaymentAttempt();
        attempt.setPayment(payment);
        attempt.setAttemptNumber(
                lastAttemptNumber == null ? 1L : lastAttemptNumber + 1L
        );
        attempt.setStatus(outcome);
        attempt.setFailureReason(failureReason);
        attempt.setIdempotencyKey(idempotencyKey);
        attempt.setOperationType(operation);
        attempt.setCreatedAt(Instant.now());

        PaymentAttempt savedAttempt =
                paymentAttemptRepository.saveAndFlush(attempt);
        payment.setStatus(outcome);
        paymentRepository.save(payment);

        return new PaymentAttemptOperationResult(
                toAttemptResponse(savedAttempt),
                false
        );
    }

    private boolean matchesProcessingRequest(
            PaymentAttempt attempt,
            PaymentOperation operation,
            PaymentStatus outcome,
            String failureReason) {

        return attempt.getOperationType() == operation
                && attempt.getStatus() == outcome
                && Objects.equals(attempt.getFailureReason(), failureReason);
    }

    private void validateTransition(
            PaymentStatus currentStatus,
            PaymentOperation operation) {

        if (operation == PaymentOperation.PROCESS
                && currentStatus != PaymentStatus.PENDING) {
            throw new ResponseStatusException(
                    HttpStatus.CONFLICT,
                    "Only a pending payment can be processed; use retry for failed or timed-out payments"
            );
        }

        if (operation == PaymentOperation.RETRY) {
            if (currentStatus == PaymentStatus.SUCCESS) {
                throw successfulPaymentCannotBeRetried();
            }
            if (currentStatus != PaymentStatus.FAILED
                    && currentStatus != PaymentStatus.TIMEOUT) {
                throw new ResponseStatusException(
                        HttpStatus.CONFLICT,
                        "Only failed or timed-out payments can be retried"
                );
            }
        }
    }

    private void validateOutcome(PaymentStatus outcome) {
        if (outcome == null || outcome == PaymentStatus.PENDING) {
            throw new ResponseStatusException(
                    HttpStatus.BAD_REQUEST,
                    "Outcome must be SUCCESS, FAILED, or TIMEOUT"
            );
        }
    }

    private ResponseStatusException successfulPaymentCannotBeRetried() {
        return new ResponseStatusException(
                HttpStatus.CONFLICT,
                "A successful payment cannot be retried"
        );
    }

    private ResponseStatusException processingConflict() {
        return new ResponseStatusException(
                HttpStatus.CONFLICT,
                "Idempotency key already used with different processing details."
        );
    }

    private ResponseStatusException paymentNotFound(Long paymentId) {
        return new ResponseStatusException(
                HttpStatus.NOT_FOUND,
                "Payment not found with ID: " + paymentId
        );
    }

    // Compare payment details
    private boolean matchesRequest(Payment payment, PaymentRequest request) {

        return payment.getAmount().compareTo(request.getAmount()) == 0
                && payment.getCurrency().equals(request.getCurrency());
    }

    // HTTP 409 Conflict
    private ResponseStatusException conflict() {

        return new ResponseStatusException(
                HttpStatus.CONFLICT,
                "Idempotency key already used with different payment details"
        );
    }
}
