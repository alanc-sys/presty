package com.presty.ledger.application;

import com.presty.ledger.LedgerEntryCommand;
import com.presty.ledger.LedgerEntryType;
import com.presty.ledger.LedgerEntryView;
import com.presty.ledger.LedgerFacade;
import com.presty.ledger.domain.LedgerEntry;
import com.presty.ledger.persistence.LedgerEntryRepository;
import com.presty.shared.error.BusinessRuleException;
import com.presty.shared.money.MoneyUtils;
import com.presty.shared.time.BusinessClock;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.util.Collection;
import java.util.List;
import java.util.UUID;

@Service
public class LedgerService implements LedgerFacade {

    private final LedgerEntryRepository repository;
    private final BusinessClock clock;

    public LedgerService(LedgerEntryRepository repository, BusinessClock clock) {
        this.repository = repository;
        this.clock = clock;
    }

    @Override
    @Transactional
    public LedgerEntryView recordEntry(LedgerEntryCommand command) {
        BigDecimal currentBalance = getCurrentBalance(command.loanId());
        BigDecimal balanceAfter = MoneyUtils.scaleMoney(currentBalance.add(command.amount()));
        if (MoneyUtils.isNegative(balanceAfter)) {
            throw new BusinessRuleException(
                    "LEDGER_NEGATIVE_BALANCE",
                    "Ledger entry would result in a negative loan balance (" + balanceAfter + ")"
            );
        }

        LedgerEntry entry = new LedgerEntry(
                UUID.randomUUID(),
                command.loanId(),
                command.paymentId(),
                command.installmentId(),
                command.entryType(),
                command.amount(),
                balanceAfter,
                command.referenceEntryId(),
                command.notes(),
                command.createdBy(),
                clock.now()
        );
        repository.saveAndFlush(entry);
        return entry.toView();
    }

    @Override
    @Transactional(readOnly = true)
    public List<LedgerEntryView> getEntriesForLoan(UUID loanId) {
        return repository.findByLoanIdOrderByCreatedAtAscIdAsc(loanId)
                .stream()
                .map(LedgerEntry::toView)
                .toList();
    }

    @Override
    @Transactional(readOnly = true)
    public List<LedgerEntryView> getEntriesForPayment(UUID paymentId) {
        return repository.findByPaymentIdOrderByCreatedAtAscIdAsc(paymentId)
                .stream()
                .map(LedgerEntry::toView)
                .toList();
    }

    @Override
    @Transactional(readOnly = true)
    public BigDecimal getCurrentBalance(UUID loanId) {
        return MoneyUtils.scaleMoney(repository.sumAmountByLoanId(loanId));
    }

    @Override
    @Transactional(readOnly = true)
    public BigDecimal sumAmountsByLoansAndTypes(
            Collection<UUID> loanIds,
            Collection<LedgerEntryType> entryTypes
    ) {
        if (loanIds == null || loanIds.isEmpty() || entryTypes == null || entryTypes.isEmpty()) {
            return MoneyUtils.ZERO;
        }
        return MoneyUtils.scaleMoney(repository.sumAmountByLoanIdInAndEntryTypeIn(loanIds, entryTypes));
    }
}
