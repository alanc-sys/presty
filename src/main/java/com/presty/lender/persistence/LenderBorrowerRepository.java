package com.presty.lender.persistence;

import com.presty.lender.LenderBorrowerStatus;
import com.presty.lender.domain.LenderBorrower;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

public interface LenderBorrowerRepository extends JpaRepository<LenderBorrower, UUID> {

    Optional<LenderBorrower> findByLenderIdAndBorrowerUserId(UUID lenderId, UUID borrowerUserId);

    List<LenderBorrower> findByLenderIdOrderByCreatedAtDesc(UUID lenderId);

    List<LenderBorrower> findByLenderIdAndStatusOrderByCreatedAtDesc(UUID lenderId, LenderBorrowerStatus status);

    long countByBorrowerUserIdAndStatus(UUID borrowerUserId, LenderBorrowerStatus status);
}
