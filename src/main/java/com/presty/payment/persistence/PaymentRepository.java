package com.presty.payment.persistence;

import com.presty.payment.PaymentStatus;
import com.presty.payment.domain.Payment;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

public interface PaymentRepository extends JpaRepository<Payment, UUID> {

    List<Payment> findByLoanIdOrderByCreatedAtDesc(UUID loanId);

    Optional<Payment> findTopByLoanIdAndStatusOrderByConfirmedAtDescIdDesc(UUID loanId, PaymentStatus status);
}
