package com.presty.loan.persistence;

import com.presty.loan.LoanStatus;
import com.presty.loan.domain.Loan;
import jakarta.persistence.LockModeType;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.math.BigDecimal;
import java.util.Collection;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

public interface LoanRepository extends JpaRepository<Loan, UUID> {

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("SELECT l FROM Loan l WHERE l.id = :id")
    Optional<Loan> findByIdForUpdate(@Param("id") UUID id);

    List<Loan> findByLenderIdOrderByCreatedAtDesc(UUID lenderId);

    List<Loan> findByBorrowerUserIdOrderByCreatedAtDesc(UUID borrowerUserId);

    @Query("""
            SELECT COALESCE(SUM(l.principalAmount), 0)
            FROM Loan l
            WHERE l.lenderId = :lenderId
              AND l.borrowerUserId = :borrowerUserId
              AND l.status IN :statuses
            """)
    BigDecimal sumPrincipalByLenderAndBorrowerAndStatusIn(
            @Param("lenderId") UUID lenderId,
            @Param("borrowerUserId") UUID borrowerUserId,
            @Param("statuses") Collection<LoanStatus> statuses
    );
}
