package com.presty.ledger;

import java.math.BigDecimal;
import java.util.Collection;
import java.util.List;
import java.util.UUID;

/**
 * Public cross-module facade for the append-only financial ledger.
 * Callers mutating a loan must hold a pessimistic SELECT ... FOR UPDATE lock on the target Loan.
 */
public interface LedgerFacade {

    LedgerEntryView recordEntry(LedgerEntryCommand command);

    List<LedgerEntryView> getEntriesForLoan(UUID loanId);

    List<LedgerEntryView> getEntriesForPayment(UUID paymentId);

    BigDecimal getCurrentBalance(UUID loanId);

    BigDecimal sumAmountsByLoansAndTypes(Collection<UUID> loanIds, Collection<LedgerEntryType> entryTypes);
}
