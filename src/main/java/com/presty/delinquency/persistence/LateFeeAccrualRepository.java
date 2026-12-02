package com.presty.delinquency.persistence;

import com.presty.delinquency.domain.LateFeeAccrual;
import org.springframework.data.jpa.repository.JpaRepository;

import java.time.LocalDate;
import java.util.UUID;

public interface LateFeeAccrualRepository extends JpaRepository<LateFeeAccrual, UUID> {

    boolean existsByInstallmentIdAndAccrualDate(UUID installmentId, LocalDate accrualDate);
}
