package com.paymentgateway.idempotentpaymentgateway;

import java.util.List;
import java.util.Optional;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.springframework.http.HttpStatus;
import org.springframework.web.server.ResponseStatusException;

import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class PaymentServiceOwnershipTest {

    private static final Long PAYMENT_ID = 47L;
    private static final String OWNER_A = "owner-a@example.com";
    private static final String OWNER_B = "owner-b@example.com";

    @Mock
    private PaymentRepository paymentRepository;

    @Mock
    private PaymentAttemptRepository paymentAttemptRepository;

    @Mock
    private PaymentRetryProperties paymentRetryProperties;

    @Mock
    private UserRepository userRepository;

    @InjectMocks
    private PaymentService paymentService;

    @Test
    void listsOnlyPaymentsSelectedForAuthenticatedOwner() {
        List<Payment> ownerPayments = List.of(payment(OWNER_A));
        when(paymentRepository.findAllByOwner_Email(OWNER_A))
                .thenReturn(ownerPayments);

        assertSame(ownerPayments, paymentService.getAllPayments(OWNER_A));
        verify(paymentRepository).findAllByOwner_Email(OWNER_A);
        verify(paymentRepository, never()).findAll();
    }

    @Test
    void retrievesPaymentOnlyThroughOwnerScopedLookup() {
        Payment payment = payment(OWNER_A);
        when(paymentRepository.findByIdAndOwner_Email(PAYMENT_ID, OWNER_A))
                .thenReturn(Optional.of(payment));

        assertSame(payment, paymentService.getPaymentById(PAYMENT_ID, OWNER_A));
    }

    @Test
    void otherOwnerAndMissingPaymentHaveTheSameNotFoundResponse() {
        when(paymentRepository.findByIdAndOwner_Email(PAYMENT_ID, OWNER_B))
                .thenReturn(Optional.empty());
        when(paymentRepository.findByIdAndOwner_Email(PAYMENT_ID, OWNER_A))
                .thenReturn(Optional.empty());

        ResponseStatusException otherOwnerError = assertNotFound(
                () -> paymentService.getPaymentById(PAYMENT_ID, OWNER_B)
        );
        ResponseStatusException missingPaymentError = assertNotFound(
                () -> paymentService.getPaymentById(PAYMENT_ID, OWNER_A)
        );

        assertEquals(missingPaymentError.getStatusCode(),
                otherOwnerError.getStatusCode());
        assertEquals(missingPaymentError.getReason(),
                otherOwnerError.getReason());
        verify(paymentRepository).findByIdAndOwner_Email(PAYMENT_ID, OWNER_B);
        verify(paymentRepository).findByIdAndOwner_Email(PAYMENT_ID, OWNER_A);
    }

    @Test
    void excludesUnassignedLegacyPaymentsFromEveryOwnerList() {
        when(paymentRepository.findAllByOwner_Email(OWNER_A))
                .thenReturn(List.of());
        when(paymentRepository.findAllByOwner_Email(OWNER_B))
                .thenReturn(List.of());

        assertEquals(List.of(), paymentService.getAllPayments(OWNER_A));
        assertEquals(List.of(), paymentService.getAllPayments(OWNER_B));
        verify(paymentRepository).findAllByOwner_Email(OWNER_A);
        verify(paymentRepository).findAllByOwner_Email(OWNER_B);
        verify(paymentRepository, never()).findAll();
    }

    @Test
    void blocksEveryMutationAndHistoryAccessForAnotherOwnersPayment() {
        when(paymentRepository.findByIdForUpdateAndOwner_Email(
                PAYMENT_ID,
                OWNER_B
        )).thenReturn(Optional.empty());
        when(paymentRepository.findByIdAndOwner_Email(PAYMENT_ID, OWNER_B))
                .thenReturn(Optional.empty());

        assertNotFound(() -> paymentService.updatePaymentStatus(
                PAYMENT_ID,
                "status-key",
                PaymentStatus.SUCCESS,
                OWNER_B
        ));
        assertNotFound(() -> paymentService.recordPaymentAttempt(
                PAYMENT_ID,
                "attempt-key",
                new PaymentAttemptRequest(),
                OWNER_B
        ));
        assertNotFound(() -> paymentService.processPayment(
                PAYMENT_ID,
                "process-key",
                new PaymentProcessRequest(),
                OWNER_B
        ));
        assertNotFound(() -> paymentService.retryPayment(
                PAYMENT_ID,
                "retry-key",
                new PaymentProcessRequest(),
                OWNER_B
        ));
        assertNotFound(() -> paymentService.getPaymentAttemptHistory(
                PAYMENT_ID,
                OWNER_B
        ));

        verify(paymentRepository, org.mockito.Mockito.times(4))
                .findByIdForUpdateAndOwner_Email(PAYMENT_ID, OWNER_B);
        verify(paymentRepository).findByIdAndOwner_Email(PAYMENT_ID, OWNER_B);
        verifyNoInteractions(paymentAttemptRepository);
    }

    @Test
    void replaysProcessingAttemptForItsOwner() {
        Payment payment = payment(OWNER_A);
        PaymentAttempt existingAttempt = attempt(
                payment,
                PaymentOperation.PROCESS,
                PaymentStatus.SUCCESS
        );
        when(paymentRepository.findByIdForUpdateAndOwner_Email(
                PAYMENT_ID,
                OWNER_A
        )).thenReturn(Optional.of(payment));
        when(paymentAttemptRepository.findByPayment_IdAndIdempotencyKey(
                PAYMENT_ID,
                "process-key"
        )).thenReturn(Optional.of(existingAttempt));

        PaymentAttemptOperationResult result = paymentService.processPayment(
                PAYMENT_ID,
                "process-key",
                processRequest(PaymentStatus.SUCCESS),
                OWNER_A
        );

        assertTrue(result.replayed());
        assertEquals(PaymentStatus.SUCCESS, result.attempt().status());
        verify(paymentAttemptRepository, never())
                .saveAndFlush(org.mockito.ArgumentMatchers.any(PaymentAttempt.class));
    }

    @Test
    void replaysRetryAttemptForItsOwner() {
        Payment payment = payment(OWNER_A);
        payment.setStatus(PaymentStatus.FAILED);
        PaymentAttempt existingAttempt = attempt(
                payment,
                PaymentOperation.RETRY,
                PaymentStatus.TIMEOUT
        );
        when(paymentRepository.findByIdForUpdateAndOwner_Email(
                PAYMENT_ID,
                OWNER_A
        )).thenReturn(Optional.of(payment));
        when(paymentAttemptRepository.findByPayment_IdAndIdempotencyKey(
                PAYMENT_ID,
                "retry-key"
        )).thenReturn(Optional.of(existingAttempt));

        PaymentAttemptOperationResult result = paymentService.retryPayment(
                PAYMENT_ID,
                "retry-key",
                processRequest(PaymentStatus.TIMEOUT),
                OWNER_A
        );

        assertTrue(result.replayed());
        assertEquals(PaymentStatus.TIMEOUT, result.attempt().status());
        verify(paymentAttemptRepository, never())
                .saveAndFlush(org.mockito.ArgumentMatchers.any(PaymentAttempt.class));
    }

    private ResponseStatusException assertNotFound(
            org.junit.jupiter.api.function.Executable operation) {
        ResponseStatusException exception = assertThrows(
                ResponseStatusException.class,
                operation
        );
        assertEquals(HttpStatus.NOT_FOUND, exception.getStatusCode());
        return exception;
    }

    private Payment payment(String ownerEmail) {
        Payment payment = new Payment();
        payment.setOwner(user(ownerEmail));
        payment.setStatus(PaymentStatus.PENDING);
        return payment;
    }

    private User user(String email) {
        User user = new User();
        user.setEmail(email);
        return user;
    }

    private PaymentAttempt attempt(
            Payment payment,
            PaymentOperation operation,
            PaymentStatus status) {
        PaymentAttempt attempt = new PaymentAttempt();
        attempt.setPayment(payment);
        attempt.setOperationType(operation);
        attempt.setStatus(status);
        attempt.setAttemptNumber(1);
        attempt.setIdempotencyKey(
                operation == PaymentOperation.PROCESS ? "process-key" : "retry-key"
        );
        return attempt;
    }

    private PaymentProcessRequest processRequest(PaymentStatus outcome) {
        PaymentProcessRequest request = new PaymentProcessRequest();
        request.setOutcome(outcome);
        return request;
    }
}
