package com.presty.ledger.persistence;

import com.presty.ledger.LedgerEntryType;
import com.presty.ledger.domain.LedgerEntry;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.math.BigDecimal;
import java.util.Collection;
import java.util.List;
import java.util.UUID;

public interface LedgerEntryRepository extends JpaRepository<LedgerEntry, UUID> {

    List<LedgerEntry> findByLoanIdOrderByCreatedAtAscIdAsc(UUID loanId);

    List<LedgerEntry> findByPaymentIdOrderByCreatedAtAscIdAsc(UUID paymentId);

    @Query("SELECT COALESCE(SUM(e.amount), 0) FROM LedgerEntry e WHERE e.loanId = :loanId")
    BigDecimal sumAmountByLoanId(@Param("loanId") UUID loanId);

    @Query("""
            SELECT COALESCE(SUM(e.amount), 0)
            FROM LedgerEntry e
            WHERE e.loanId IN :loanIds AND e.entryType IN :entryTypes
            """)
    BigDecimal sumAmountByLoanIdInAndEntryTypeIn(
            @Param("loanIds") Collection<UUID> loanIds,
            @Param("entryTypes") Collection<LedgerEntryType> entryTypes
    );
}
