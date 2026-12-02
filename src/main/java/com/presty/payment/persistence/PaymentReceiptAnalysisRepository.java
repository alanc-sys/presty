package com.presty.payment.persistence;

import com.presty.payment.domain.PaymentReceiptAnalysis;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.Optional;
import java.util.UUID;

public interface PaymentReceiptAnalysisRepository extends JpaRepository<PaymentReceiptAnalysis, UUID> {

    Optional<PaymentReceiptAnalysis> findByPaymentId(UUID paymentId);
}
