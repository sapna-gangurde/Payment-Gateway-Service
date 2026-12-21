
package com.paymentgateway.idempotentpaymentgateway;

import org.springframework.stereotype.Service;
import org.springframework.http.HttpStatus;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.web.server.ResponseStatusException;

@Service
public class PaymentService {

    private final PaymentRepository paymentRepository;

    public PaymentService(PaymentRepository paymentRepository) {
        this.paymentRepository = paymentRepository;
    }

    public Payment createPayment(PaymentRequest request, String idempotencyKey) {

        var existingPayment = paymentRepository.findByIdempotencyKey(idempotencyKey);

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
        payment.setStatus("PENDING");
        payment.setIdempotencyKey(idempotencyKey);

        try {
            return paymentRepository.saveAndFlush(payment);
        } catch (DataIntegrityViolationException exception) {
            var concurrentPayment = paymentRepository.findByIdempotencyKey(idempotencyKey);

            if (concurrentPayment.isEmpty()) {
                throw exception;
            }

            Payment existing = concurrentPayment.get();
            if (matchesRequest(existing, request)) {
                return existing;
            }

            throw conflict();
        }
    }

    private boolean matchesRequest(Payment payment, PaymentRequest request) {
        return payment.getAmount().compareTo(request.getAmount()) == 0
                && payment.getCurrency().equals(request.getCurrency());
    }

    private ResponseStatusException conflict() {
        return new ResponseStatusException(
                HttpStatus.CONFLICT,
                "Idempotency key already used with different payment details"
        );
    }
}
