package com.paymentgateway.idempotentpaymentgateway;

import java.util.List;
import java.util.Optional;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface PaymentAttemptRepository
        extends JpaRepository<PaymentAttempt, Long> {

    @Query("""
            select max(attempt.attemptNumber)
            from PaymentAttempt attempt
            where attempt.payment.id = :paymentId
            """)
    Long findMaxAttemptNumberByPaymentId(@Param("paymentId") Long paymentId);

    long countByPayment_Id(Long paymentId);

    Optional<PaymentAttempt> findByPayment_IdAndIdempotencyKey(
            Long paymentId,
            String idempotencyKey
    );

    List<PaymentAttempt> findAllByPayment_IdOrderByAttemptNumberAsc(Long paymentId);
}
