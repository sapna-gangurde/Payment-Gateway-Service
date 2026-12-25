
package com.paymentgateway.idempotentpaymentgateway;

import java.util.List;
import java.util.Optional;

import jakarta.persistence.LockModeType;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface PaymentRepository extends JpaRepository<Payment, Long> {

    Optional<Payment> findByIdempotencyKeyAndOwner_Email(
            String idempotencyKey,
            String ownerEmail
    );

    boolean existsByIdempotencyKey(String idempotencyKey);

    Optional<Payment> findByIdAndOwner_Email(Long id, String ownerEmail);

    List<Payment> findAllByOwner_Email(String ownerEmail);

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("""
            select payment
            from Payment payment
            where payment.id = :id
              and payment.owner.email = :ownerEmail
            """)
    Optional<Payment> findByIdForUpdateAndOwner_Email(
            @Param("id") Long id,
            @Param("ownerEmail") String ownerEmail
    );
}

