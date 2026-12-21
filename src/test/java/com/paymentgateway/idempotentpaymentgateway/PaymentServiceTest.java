package com.paymentgateway.idempotentpaymentgateway;

import java.math.BigDecimal;
import java.util.Optional;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.http.HttpStatus;
import org.springframework.web.server.ResponseStatusException;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

@ExtendWith(MockitoExtension.class)
class PaymentServiceTest {

    @Mock
    private PaymentRepository paymentRepository;

    @InjectMocks
    private PaymentService paymentService;

    @Test
    void returnsExistingPaymentForIdenticalRequest() {
        Payment existing = payment("1500.00", "INR");
        when(paymentRepository.findByIdempotencyKey("PAY123"))
                .thenReturn(Optional.of(existing));

        Payment result = paymentService.createPayment(request("1500"), "PAY123");

        assertSame(existing, result);
        verify(paymentRepository, never()).saveAndFlush(any(Payment.class));
    }

    @Test
    void rejectsDifferentDetailsForExistingKey() {
        Payment existing = payment("1500.00", "INR");
        when(paymentRepository.findByIdempotencyKey("PAY123"))
                .thenReturn(Optional.of(existing));

        ResponseStatusException exception = assertThrows(
                ResponseStatusException.class,
                () -> paymentService.createPayment(request("2500"), "PAY123")
        );

        assertEquals(HttpStatus.CONFLICT, exception.getStatusCode());
        verify(paymentRepository, never()).saveAndFlush(any(Payment.class));
    }

    @Test
    void reloadsPaymentWhenInsertHitsUniqueConstraint() {
        Payment existing = payment("1500.00", "INR");
        when(paymentRepository.findByIdempotencyKey("PAY123"))
                .thenReturn(Optional.empty(), Optional.of(existing));
        when(paymentRepository.saveAndFlush(any(Payment.class)))
                .thenThrow(new DataIntegrityViolationException("duplicate key"));

        Payment result = paymentService.createPayment(request("1500"), "PAY123");

        assertSame(existing, result);
    }

    @Test
    void rejectsDifferentDetailsWhenInsertHitsUniqueConstraint() {
        Payment existing = payment("1500.00", "INR");
        when(paymentRepository.findByIdempotencyKey("PAY123"))
                .thenReturn(Optional.empty(), Optional.of(existing));
        when(paymentRepository.saveAndFlush(any(Payment.class)))
                .thenThrow(new DataIntegrityViolationException("duplicate key"));

        ResponseStatusException exception = assertThrows(
                ResponseStatusException.class,
                () -> paymentService.createPayment(request("2500"), "PAY123")
        );

        assertEquals(HttpStatus.CONFLICT, exception.getStatusCode());
    }

    private Payment payment(String amount, String currency) {
        Payment payment = new Payment();
        payment.setAmount(new BigDecimal(amount));
        payment.setCurrency(currency);
        payment.setIdempotencyKey("PAY123");
        return payment;
    }

    private PaymentRequest request(String amount) {
        PaymentRequest request = new PaymentRequest();
        request.setAmount(new BigDecimal(amount));
        request.setCurrency("INR");
        return request;
    }
}
