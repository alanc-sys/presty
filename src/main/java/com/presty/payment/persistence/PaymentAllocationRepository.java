package com.presty.payment.persistence;

import com.presty.payment.domain.PaymentAllocation;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.UUID;

public interface PaymentAllocationRepository extends JpaRepository<PaymentAllocation, UUID> {

    List<PaymentAllocation> findByPaymentIdOrderByCreatedAtAscIdAsc(UUID paymentId);
}
