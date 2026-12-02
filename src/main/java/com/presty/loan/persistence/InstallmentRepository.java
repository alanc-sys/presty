package com.presty.loan.persistence;

import com.presty.loan.InstallmentStatus;
import com.presty.loan.domain.Installment;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.time.LocalDate;
import java.util.Collection;
import java.util.List;
import java.util.UUID;

public interface InstallmentRepository extends JpaRepository<Installment, UUID> {

    List<Installment> findByLoanIdOrderByInstallmentNumberAsc(UUID loanId);

    List<Installment> findByLoanIdAndStatusNotOrderByInstallmentNumberAsc(UUID loanId, InstallmentStatus excludedStatus);

    List<Installment> findByLoanIdInOrderByDueDateAscInstallmentNumberAsc(Collection<UUID> loanIds);

    @Query("""
            SELECT i FROM Installment i
            JOIN Loan l ON i.loanId = l.id
            WHERE i.status IN ('PENDING', 'PARTIAL', 'OVERDUE')
              AND l.status IN ('ACTIVE', 'DELINQUENT')
              AND i.dueDate <= :cutoffDate
            ORDER BY i.dueDate ASC, i.installmentNumber ASC
            """)
    List<Installment> findOpenDueOnOrBefore(@Param("cutoffDate") LocalDate cutoffDate);

    @Query("""
            SELECT i FROM Installment i
            JOIN Loan l ON i.loanId = l.id
            WHERE l.lenderId = :lenderId
              AND i.status IN ('PENDING', 'PARTIAL', 'OVERDUE')
              AND l.status IN ('ACTIVE', 'DELINQUENT')
              AND i.dueDate <= :cutoffDate
            ORDER BY i.dueDate ASC, i.installmentNumber ASC
            """)
    List<Installment> findOpenForLenderDueOnOrBefore(
            @Param("lenderId") UUID lenderId,
            @Param("cutoffDate") LocalDate cutoffDate
    );
}
