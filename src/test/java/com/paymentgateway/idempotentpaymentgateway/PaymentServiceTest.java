
package com.paymentgateway.idempotentpaymentgateway;

import java.math.BigDecimal;
import java.util.List;
import java.util.Optional;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;

import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.http.HttpStatus;
import org.springframework.web.server.ResponseStatusException;

import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class PaymentServiceTest {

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

    private static final String OWNER_EMAIL = "student@example.com";


    // TEST 1: Same key + same payment details
    @Test
    void returnsExistingPaymentForIdenticalRequest() {

        Payment existing = payment("1500.00", "INR");
        givenOwner(OWNER_EMAIL);

        when(paymentRepository.findByIdempotencyKeyAndOwner_Email(
                "PAY123",
                OWNER_EMAIL
        ))
                .thenReturn(Optional.of(existing));

        Payment result = paymentService.createPayment(
                request("1500"), "PAY123", OWNER_EMAIL
        );

        assertSame(existing, result);

        verify(paymentRepository, never())
                .saveAndFlush(any(Payment.class));
    }


    // TEST 2: Same key + different payment amount
    @Test
    void rejectsDifferentDetailsForExistingKey() {

        Payment existing = payment("1500.00", "INR");
        givenOwner(OWNER_EMAIL);

        when(paymentRepository.findByIdempotencyKeyAndOwner_Email(
                "PAY123",
                OWNER_EMAIL
        ))
                .thenReturn(Optional.of(existing));

        ResponseStatusException exception = assertThrows(
                ResponseStatusException.class,
                () -> paymentService.createPayment(
                        request("2500"), "PAY123", OWNER_EMAIL
                )
        );

        assertEquals(HttpStatus.CONFLICT, exception.getStatusCode());

        verify(paymentRepository, never())
                .saveAndFlush(any(Payment.class));
    }


    // TEST 3: Concurrent duplicate with identical details
    @Test
    void reloadsPaymentWhenInsertHitsUniqueConstraint() {

        Payment existing = payment("1500.00", "INR");
        givenOwner(OWNER_EMAIL);

        when(paymentRepository.findByIdempotencyKeyAndOwner_Email(
                "PAY123",
                OWNER_EMAIL
        ))
                .thenReturn(Optional.empty(), Optional.of(existing));

        when(paymentRepository.saveAndFlush(any(Payment.class)))
                .thenThrow(new DataIntegrityViolationException("duplicate key"));

        Payment result = paymentService.createPayment(
                request("1500"), "PAY123", OWNER_EMAIL
        );

        assertSame(existing, result);
    }


    // TEST 4: Concurrent duplicate with different details
    @Test
    void rejectsDifferentDetailsWhenInsertHitsUniqueConstraint() {

        Payment existing = payment("1500.00", "INR");
        givenOwner(OWNER_EMAIL);

        when(paymentRepository.findByIdempotencyKeyAndOwner_Email(
                "PAY123",
                OWNER_EMAIL
        ))
                .thenReturn(Optional.empty(), Optional.of(existing));

        when(paymentRepository.saveAndFlush(any(Payment.class)))
                .thenThrow(new DataIntegrityViolationException("duplicate key"));

        ResponseStatusException exception = assertThrows(
                ResponseStatusException.class,
                () -> paymentService.createPayment(
                        request("2500"), "PAY123", OWNER_EMAIL
                )
        );

        assertEquals(HttpStatus.CONFLICT, exception.getStatusCode());
    }


    // TEST 5: New payment creation
    @Test
    void createsNewPaymentWhenKeyDoesNotExist() {

        givenOwner(OWNER_EMAIL);
        when(paymentRepository.findByIdempotencyKeyAndOwner_Email(
                "NEW123",
                OWNER_EMAIL
        ))
                .thenReturn(Optional.empty());

        when(paymentRepository.saveAndFlush(any(Payment.class)))
                .thenAnswer(invocation -> invocation.getArgument(0));

        Payment result = paymentService.createPayment(
                request("500"), "NEW123", OWNER_EMAIL
        );

        assertEquals(new BigDecimal("500"), result.getAmount());
        assertEquals("INR", result.getCurrency());
        assertEquals(PaymentStatus.PENDING, result.getStatus());
        assertEquals("NEW123", result.getIdempotencyKey());
        assertEquals(OWNER_EMAIL, result.getOwner().getEmail());

        verify(paymentRepository)
                .saveAndFlush(any(Payment.class));
    }


    // TEST 6: Same key + different currency
    @Test
    void rejectsDifferentCurrencyForExistingKey() {

        Payment existing = payment("1500.00", "INR");
        givenOwner(OWNER_EMAIL);

        when(paymentRepository.findByIdempotencyKeyAndOwner_Email(
                "PAY123",
                OWNER_EMAIL
        ))
                .thenReturn(Optional.of(existing));

        ResponseStatusException exception = assertThrows(
                ResponseStatusException.class,
                () -> paymentService.createPayment(
                        requestWithCurrency("1500", "USD"),
                        "PAY123",
                        OWNER_EMAIL
                )
        );

        assertEquals(HttpStatus.CONFLICT, exception.getStatusCode());
    }


    // TEST 7: Database error when duplicate cannot be found
    @Test
    void propagatesDatabaseErrorWhenConcurrentPaymentCannotBeFound() {

        givenOwner(OWNER_EMAIL);
        when(paymentRepository.findByIdempotencyKeyAndOwner_Email(
                "PAY123",
                OWNER_EMAIL
        ))
                .thenReturn(Optional.empty(), Optional.empty());

        when(paymentRepository.saveAndFlush(any(Payment.class)))
                .thenThrow(new DataIntegrityViolationException("database error"));

        assertThrows(
                DataIntegrityViolationException.class,
                () -> paymentService.createPayment(
                        request("1500"), "PAY123", OWNER_EMAIL
                )
        );
    }

    @Test
    void rejectsCrossUserKeyCollisionWithoutReturningExistingPayment() {
        String otherOwner = "other@example.com";
        givenOwner(otherOwner);
        when(paymentRepository.findByIdempotencyKeyAndOwner_Email(
                "PAY123",
                otherOwner
        )).thenReturn(Optional.empty());
        when(paymentRepository.saveAndFlush(any(Payment.class)))
                .thenThrow(new DataIntegrityViolationException("duplicate key"));
        when(paymentRepository.existsByIdempotencyKey("PAY123"))
                .thenReturn(true);

        ResponseStatusException exception = assertThrows(
                ResponseStatusException.class,
                () -> paymentService.createPayment(
                        request("1500"),
                        "PAY123",
                        otherOwner
                )
        );

        assertEquals(HttpStatus.CONFLICT, exception.getStatusCode());
        verify(paymentRepository, never())
                .findByIdempotencyKeyAndOwner_Email("PAY123", OWNER_EMAIL);
    }

    @Test
    void retrievesAllPaymentsFromRepository() {

        List<Payment> payments = List.of(payment("1500.00", "INR"));
        when(paymentRepository.findAllByOwner_Email(OWNER_EMAIL))
                .thenReturn(payments);

        assertSame(payments, paymentService.getAllPayments(OWNER_EMAIL));
        verify(paymentRepository).findAllByOwner_Email(OWNER_EMAIL);
    }


    // Helper method: Create an existing payment
    private Payment payment(String amount, String currency) {

        Payment payment = new Payment();

        payment.setAmount(new BigDecimal(amount));
        payment.setCurrency(currency);
        payment.setIdempotencyKey("PAY123");
        payment.setOwner(user(OWNER_EMAIL));

        return payment;
    }

    private void givenOwner(String email) {
        when(userRepository.findByEmail(email))
                .thenReturn(Optional.of(user(email)));
    }

    private User user(String email) {
        User user = new User();
        user.setEmail(email);
        return user;
    }


    // Helper method: Create a payment request in INR
    private PaymentRequest request(String amount) {

        PaymentRequest request = new PaymentRequest();

        request.setAmount(new BigDecimal(amount));
        request.setCurrency("INR");

        return request;
    }


    // Helper method: Create a payment request with a specified currency
    private PaymentRequest requestWithCurrency(String amount, String currency) {

        PaymentRequest request = new PaymentRequest();

        request.setAmount(new BigDecimal(amount));
        request.setCurrency(currency);

        return request;
    }
}
