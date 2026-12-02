package com.presty.lender.persistence;

import com.presty.lender.LenderApprovalStatus;
import com.presty.lender.domain.Lender;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

public interface LenderRepository extends JpaRepository<Lender, UUID> {

    Optional<Lender> findByUserId(UUID userId);

    boolean existsByUserId(UUID userId);

    Optional<Lender> findByInviteCodeIgnoreCase(String inviteCode);

    boolean existsByInviteCodeIgnoreCase(String inviteCode);

    List<Lender> findByApprovalStatusOrderByCreatedAtAsc(LenderApprovalStatus approvalStatus);

    List<Lender> findByApprovalStatusAndActiveTrueAndAcceptsPublicRequestsTrueOrderByDisplayNameAsc(
            LenderApprovalStatus approvalStatus
    );
}
