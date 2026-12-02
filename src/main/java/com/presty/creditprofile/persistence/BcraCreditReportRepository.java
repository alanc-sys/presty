package com.presty.creditprofile.persistence;

import com.presty.creditprofile.domain.BcraCreditReport;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.Optional;
import java.util.UUID;

public interface BcraCreditReportRepository extends JpaRepository<BcraCreditReport, UUID> {

    Optional<BcraCreditReport> findTopByUserIdOrderByFetchedAtDesc(UUID userId);
}
