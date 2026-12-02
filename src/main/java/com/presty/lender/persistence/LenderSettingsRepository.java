package com.presty.lender.persistence;

import com.presty.lender.domain.LenderSettings;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.UUID;

public interface LenderSettingsRepository extends JpaRepository<LenderSettings, UUID> {
}
