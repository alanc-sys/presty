package com.presty.lender;

import java.time.Instant;
import java.util.UUID;

public record LenderSummary(
        UUID id,
        UUID userId,
        String displayName,
        boolean active,
        LenderApprovalStatus approvalStatus,
        String inviteCode,
        boolean acceptsPublicRequests,
        String description,
        Instant approvedAt,
        Instant createdAt
) {

    public boolean isOperational() {
        return active && approvalStatus == LenderApprovalStatus.APPROVED;
    }
}
