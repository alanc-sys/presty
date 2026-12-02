package com.presty.lender.application;

import com.presty.identity.IdentityFacade;
import com.presty.identity.IdentityProfileView;
import com.presty.lender.LenderBorrowerStatus;
import com.presty.lender.LenderBorrowerView;
import com.presty.lender.LenderFacade;
import com.presty.lender.LenderSettingsView;
import com.presty.lender.LenderSummary;
import com.presty.lender.domain.Lender;
import com.presty.lender.domain.LenderBorrower;
import com.presty.lender.domain.LenderSettings;
import com.presty.lender.persistence.LenderBorrowerRepository;
import com.presty.lender.persistence.LenderRepository;
import com.presty.lender.persistence.LenderSettingsRepository;
import com.presty.shared.error.ResourceNotFoundException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.Optional;
import java.util.UUID;

@Service
@Transactional(readOnly = true)
public class LenderQueryFacadeService implements LenderFacade {

    private final LenderRepository lenderRepository;
    private final LenderSettingsRepository settingsRepository;
    private final LenderBorrowerRepository borrowerRepository;
    private final IdentityFacade identityFacade;

    public LenderQueryFacadeService(
            LenderRepository lenderRepository,
            LenderSettingsRepository settingsRepository,
            LenderBorrowerRepository borrowerRepository,
            IdentityFacade identityFacade
    ) {
        this.lenderRepository = lenderRepository;
        this.settingsRepository = settingsRepository;
        this.borrowerRepository = borrowerRepository;
        this.identityFacade = identityFacade;
    }

    @Override
    public LenderSummary getLenderById(UUID lenderId) {
        return lenderRepository.findById(lenderId)
                .map(Lender::toSummary)
                .orElseThrow(() -> new ResourceNotFoundException("LENDER_NOT_FOUND", "Lender not found: " + lenderId));
    }

    @Override
    public LenderSummary getLenderByUserId(UUID userId) {
        return lenderRepository.findByUserId(userId)
                .map(Lender::toSummary)
                .orElseThrow(() -> new ResourceNotFoundException("LENDER_NOT_FOUND", "No lender found for user: " + userId));
    }

    @Override
    public LenderSettingsView getSettingsByLenderId(UUID lenderId) {
        Lender lender = lenderRepository.findById(lenderId)
                .orElseThrow(() -> new ResourceNotFoundException("LENDER_NOT_FOUND", "Lender not found: " + lenderId));
        LenderSettings settings = settingsRepository.findById(lenderId)
                .orElseThrow(() -> new ResourceNotFoundException("LENDER_SETTINGS_NOT_FOUND", "Settings not found for lender: " + lenderId));
        return settings.toView(lender);
    }

    @Override
    public Optional<LenderBorrowerView> findRelationship(UUID lenderId, UUID borrowerUserId) {
        return borrowerRepository.findByLenderIdAndBorrowerUserId(lenderId, borrowerUserId)
                .map(rel -> {
                    IdentityProfileView profile = rel.grantsDocumentAndCreditAccess()
                            ? identityFacade.getIdentityProfile(rel.getBorrowerUserId())
                            : null;
                    return rel.toView(profile);
                });
    }

    @Override
    public boolean hasDocumentAndCreditAccess(UUID lenderId, UUID borrowerUserId) {
        return borrowerRepository.findByLenderIdAndBorrowerUserId(lenderId, borrowerUserId)
                .map(LenderBorrower::grantsDocumentAndCreditAccess)
                .orElse(false);
    }

    @Override
    public long countActiveBlocksForBorrower(UUID borrowerUserId) {
        return borrowerRepository.countByBorrowerUserIdAndStatus(borrowerUserId, LenderBorrowerStatus.BLOCKED);
    }
}
