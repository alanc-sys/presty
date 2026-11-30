-- =============================================================================
-- Presty Initial Schema (V1)
-- Normalized 1NF-3NF PostgreSQL schema for personal lending (ARS, Buenos Aires)
-- Monetary amounts: NUMERIC(18, 4) | Rates: NUMERIC(8, 6)
-- Calendar dates: DATE             | Audit timestamps: TIMESTAMPTZ (UTC)
-- No ON DELETE CASCADE on financial tables (append-only / state-driven model)
-- =============================================================================

-- -----------------------------------------------------------------------------
-- 1. Identity & Global KYC (com.presty.identity)
-- -----------------------------------------------------------------------------
CREATE TABLE users (
    id                   UUID PRIMARY KEY,
    email                VARCHAR(255) NOT NULL,
    password_hash        VARCHAR(255), -- Nullable to allow future OAuth2 providers
    role                 VARCHAR(20)  NOT NULL,
    status               VARCHAR(30)  NOT NULL,
    full_name            VARCHAR(160) NOT NULL,
    document_type        VARCHAR(20),
    document_number      VARCHAR(40),
    phone                VARCHAR(40),
    address              VARCHAR(255),
    document_file_key    VARCHAR(255),
    kyc_rejection_reason TEXT,
    verified_by          UUID,
    verified_at          TIMESTAMPTZ,
    created_at           TIMESTAMPTZ  NOT NULL DEFAULT NOW(),
    updated_at           TIMESTAMPTZ  NOT NULL DEFAULT NOW(),

    CONSTRAINT uq_users_email           UNIQUE (email),
    CONSTRAINT uq_users_document_number UNIQUE (document_number),
    CONSTRAINT fk_users_verified_by     FOREIGN KEY (verified_by) REFERENCES users (id),
    CONSTRAINT chk_users_role           CHECK (role IN ('ADMIN', 'LENDER', 'BORROWER')),
    CONSTRAINT chk_users_status         CHECK (status IN ('PENDING_KYC', 'VERIFIED', 'REJECTED', 'SUSPENDED', 'BANNED')),
    CONSTRAINT chk_users_document_type  CHECK (document_type IS NULL OR document_type IN ('DNI', 'CUIT', 'CUIL', 'PASSPORT'))
);

CREATE INDEX idx_users_status ON users (status);

-- -----------------------------------------------------------------------------
-- 2. Lender Profiles, Rules & N:M Relationships (com.presty.lender)
-- -----------------------------------------------------------------------------
CREATE TABLE lenders (
    id           UUID PRIMARY KEY,
    user_id      UUID         NOT NULL,
    display_name VARCHAR(160) NOT NULL,
    active       BOOLEAN      NOT NULL DEFAULT TRUE,
    created_at   TIMESTAMPTZ  NOT NULL DEFAULT NOW(),

    CONSTRAINT uq_lenders_user_id UNIQUE (user_id),
    CONSTRAINT fk_lenders_user    FOREIGN KEY (user_id) REFERENCES users (id)
);

CREATE TABLE lender_settings (
    lender_id                     UUID           PRIMARY KEY,
    default_interest_type         VARCHAR(30)    NOT NULL,
    default_monthly_interest_rate NUMERIC(8, 6)  NOT NULL,
    min_amount                    NUMERIC(18, 4) NOT NULL,
    max_amount                    NUMERIC(18, 4) NOT NULL,
    min_installments              INT            NOT NULL,
    max_installments              INT            NOT NULL,
    default_grace_days            INT            NOT NULL DEFAULT 0,
    default_daily_late_fee_rate   NUMERIC(8, 6)  NOT NULL DEFAULT 0,
    updated_at                    TIMESTAMPTZ    NOT NULL DEFAULT NOW(),

    CONSTRAINT fk_lender_settings_lender      FOREIGN KEY (lender_id) REFERENCES lenders (id),
    CONSTRAINT chk_lender_settings_int_type   CHECK (default_interest_type IN ('FLAT_SIMPLE', 'FRENCH_AMORTIZATION')),
    CONSTRAINT chk_lender_settings_rates      CHECK (default_monthly_interest_rate >= 0 AND default_daily_late_fee_rate >= 0),
    CONSTRAINT chk_lender_settings_amounts    CHECK (min_amount > 0 AND max_amount >= min_amount),
    CONSTRAINT chk_lender_settings_inst_range CHECK (min_installments > 0 AND max_installments >= min_installments),
    CONSTRAINT chk_lender_settings_grace_days CHECK (default_grace_days >= 0)
);

-- 1NF-normalized child table for frequencies allowed by each lender
CREATE TABLE lender_allowed_frequencies (
    lender_id UUID        NOT NULL,
    frequency VARCHAR(20) NOT NULL,

    PRIMARY KEY (lender_id, frequency),
    CONSTRAINT fk_lender_allowed_freq_settings FOREIGN KEY (lender_id) REFERENCES lender_settings (lender_id),
    CONSTRAINT chk_lender_allowed_freq_value   CHECK (frequency IN ('WEEKLY', 'BIWEEKLY', 'MONTHLY'))
);

CREATE TABLE lender_borrowers (
    id               UUID PRIMARY KEY,
    lender_id        UUID           NOT NULL,
    borrower_user_id UUID           NOT NULL,
    status           VARCHAR(20)    NOT NULL DEFAULT 'ACTIVE',
    credit_limit     NUMERIC(18, 4),
    private_notes    TEXT,
    blocked_reason   TEXT,
    blocked_at       TIMESTAMPTZ,
    created_at       TIMESTAMPTZ    NOT NULL DEFAULT NOW(),
    updated_at       TIMESTAMPTZ    NOT NULL DEFAULT NOW(),

    CONSTRAINT uq_lender_borrowers_pair    UNIQUE (lender_id, borrower_user_id),
    CONSTRAINT fk_lender_borrowers_lender  FOREIGN KEY (lender_id) REFERENCES lenders (id),
    CONSTRAINT fk_lender_borrowers_user    FOREIGN KEY (borrower_user_id) REFERENCES users (id),
    CONSTRAINT chk_lender_borrowers_status CHECK (status IN ('ACTIVE', 'BLOCKED')),
    CONSTRAINT chk_lender_borrowers_limit  CHECK (credit_limit IS NULL OR credit_limit >= 0)
);

CREATE INDEX idx_lender_borrowers_borrower ON lender_borrowers (borrower_user_id, status);

-- -----------------------------------------------------------------------------
-- 3. Loan Origination & Installment Schedule (com.presty.loan)
-- -----------------------------------------------------------------------------
CREATE TABLE loans (
    id                      UUID PRIMARY KEY,
    lender_id               UUID           NOT NULL,
    borrower_user_id        UUID           NOT NULL,
    loan_product_id         UUID, -- Reserved for future closed loan products (Phase 2)
    currency                CHAR(3)        NOT NULL DEFAULT 'ARS',
    principal_amount        NUMERIC(18, 4) NOT NULL,
    interest_type           VARCHAR(30)    NOT NULL,
    monthly_interest_rate   NUMERIC(8, 6)  NOT NULL,
    effective_period_rate   NUMERIC(8, 6)  NOT NULL,
    frequency               VARCHAR(20)    NOT NULL,
    installment_count       INT            NOT NULL,
    grace_days              INT            NOT NULL DEFAULT 0,
    daily_late_fee_rate     NUMERIC(8, 6)  NOT NULL DEFAULT 0,
    total_interest_expected NUMERIC(18, 4) NOT NULL,
    total_amount_expected   NUMERIC(18, 4) NOT NULL,
    first_due_date          DATE           NOT NULL,
    disbursed_at            TIMESTAMPTZ,
    status                  VARCHAR(25)    NOT NULL,
    rejection_reason        TEXT,
    requested_by            UUID           NOT NULL,
    approved_by             UUID,
    created_at              TIMESTAMPTZ    NOT NULL DEFAULT NOW(),
    updated_at              TIMESTAMPTZ    NOT NULL DEFAULT NOW(),

    CONSTRAINT fk_loans_lender          FOREIGN KEY (lender_id) REFERENCES lenders (id),
    CONSTRAINT fk_loans_borrower        FOREIGN KEY (borrower_user_id) REFERENCES users (id),
    CONSTRAINT fk_loans_requested_by    FOREIGN KEY (requested_by) REFERENCES users (id),
    CONSTRAINT fk_loans_approved_by     FOREIGN KEY (approved_by) REFERENCES users (id),
    CONSTRAINT chk_loans_principal      CHECK (principal_amount > 0),
    CONSTRAINT chk_loans_installments   CHECK (installment_count > 0),
    CONSTRAINT chk_loans_grace_days     CHECK (grace_days >= 0),
    CONSTRAINT chk_loans_rates          CHECK (monthly_interest_rate >= 0 AND effective_period_rate >= 0 AND daily_late_fee_rate >= 0),
    CONSTRAINT chk_loans_totals         CHECK (total_interest_expected >= 0 AND total_amount_expected >= principal_amount),
    CONSTRAINT chk_loans_interest_type  CHECK (interest_type IN ('FLAT_SIMPLE', 'FRENCH_AMORTIZATION')),
    CONSTRAINT chk_loans_frequency      CHECK (frequency IN ('WEEKLY', 'BIWEEKLY', 'MONTHLY')),
    CONSTRAINT chk_loans_status         CHECK (status IN ('PENDING_APPROVAL', 'ACTIVE', 'DELINQUENT', 'PAID_OFF', 'REJECTED', 'CANCELLED'))
);

CREATE INDEX idx_loans_lender_status ON loans (lender_id, status);
CREATE INDEX idx_loans_borrower      ON loans (borrower_user_id);

CREATE TABLE installments (
    id                 UUID PRIMARY KEY,
    loan_id            UUID           NOT NULL,
    installment_number INT            NOT NULL,
    due_date           DATE           NOT NULL,
    principal_due      NUMERIC(18, 4) NOT NULL,
    interest_due       NUMERIC(18, 4) NOT NULL,
    late_fee_due       NUMERIC(18, 4) NOT NULL DEFAULT 0,
    principal_paid     NUMERIC(18, 4) NOT NULL DEFAULT 0,
    interest_paid      NUMERIC(18, 4) NOT NULL DEFAULT 0,
    late_fee_paid      NUMERIC(18, 4) NOT NULL DEFAULT 0,
    late_fee_waived    NUMERIC(18, 4) NOT NULL DEFAULT 0,
    status             VARCHAR(20)    NOT NULL DEFAULT 'PENDING',
    paid_at            TIMESTAMPTZ,
    paid_late          BOOLEAN        NOT NULL DEFAULT FALSE,

    CONSTRAINT uq_installments_loan_number      UNIQUE (loan_id, installment_number),
    CONSTRAINT fk_installments_loan             FOREIGN KEY (loan_id) REFERENCES loans (id),
    CONSTRAINT chk_installments_number          CHECK (installment_number > 0),
    CONSTRAINT chk_installments_due_non_neg     CHECK (principal_due >= 0 AND interest_due >= 0 AND late_fee_due >= 0),
    CONSTRAINT chk_installments_paid_non_neg    CHECK (principal_paid >= 0 AND interest_paid >= 0 AND late_fee_paid >= 0 AND late_fee_waived >= 0),
    CONSTRAINT chk_installments_principal_bound CHECK (principal_paid <= principal_due),
    CONSTRAINT chk_installments_interest_bound  CHECK (interest_paid <= interest_due),
    CONSTRAINT chk_installments_late_fee_bound  CHECK (late_fee_paid + late_fee_waived <= late_fee_due),
    CONSTRAINT chk_installments_status          CHECK (status IN ('PENDING', 'PARTIAL', 'PAID', 'OVERDUE'))
);

CREATE INDEX idx_installments_loan_status_due ON installments (loan_id, status, due_date);
CREATE INDEX idx_installments_overdue_scan    ON installments (status, due_date);

-- -----------------------------------------------------------------------------
-- 4. Payments & Waterfall Allocations (com.presty.payment)
-- -----------------------------------------------------------------------------
CREATE TABLE payments (
    id                   UUID PRIMARY KEY,
    loan_id              UUID           NOT NULL,
    amount               NUMERIC(18, 4) NOT NULL,
    method               VARCHAR(20)    NOT NULL,
    reference_code       VARCHAR(120),
    receipt_file_key     VARCHAR(255),
    payment_date         DATE           NOT NULL,
    status               VARCHAR(25)    NOT NULL,
    reported_by_user_id  UUID           NOT NULL,
    confirmed_by_user_id UUID,
    rejected_reason      TEXT,
    reversed_by_user_id  UUID,
    reversal_reason      TEXT,
    confirmed_at         TIMESTAMPTZ,
    reversed_at          TIMESTAMPTZ,
    created_at           TIMESTAMPTZ    NOT NULL DEFAULT NOW(),

    CONSTRAINT fk_payments_loan         FOREIGN KEY (loan_id) REFERENCES loans (id),
    CONSTRAINT fk_payments_reported_by  FOREIGN KEY (reported_by_user_id) REFERENCES users (id),
    CONSTRAINT fk_payments_confirmed_by FOREIGN KEY (confirmed_by_user_id) REFERENCES users (id),
    CONSTRAINT fk_payments_reversed_by  FOREIGN KEY (reversed_by_user_id) REFERENCES users (id),
    CONSTRAINT chk_payments_amount      CHECK (amount > 0),
    CONSTRAINT chk_payments_method      CHECK (method IN ('TRANSFER', 'CASH', 'OTHER')),
    CONSTRAINT chk_payments_status      CHECK (status IN ('PENDING_VERIFICATION', 'CONFIRMED', 'REJECTED', 'REVERSED'))
);

CREATE INDEX idx_payments_loan_status       ON payments (loan_id, status);
CREATE INDEX idx_payments_loan_confirmed_at ON payments (loan_id, confirmed_at DESC);

CREATE TABLE payment_allocations (
    id                UUID PRIMARY KEY,
    payment_id        UUID           NOT NULL,
    installment_id    UUID           NOT NULL,
    late_fee_applied  NUMERIC(18, 4) NOT NULL DEFAULT 0,
    interest_applied  NUMERIC(18, 4) NOT NULL DEFAULT 0,
    principal_applied NUMERIC(18, 4) NOT NULL DEFAULT 0,
    created_at        TIMESTAMPTZ    NOT NULL DEFAULT NOW(),

    CONSTRAINT fk_payment_alloc_payment     FOREIGN KEY (payment_id) REFERENCES payments (id),
    CONSTRAINT fk_payment_alloc_installment FOREIGN KEY (installment_id) REFERENCES installments (id),
    CONSTRAINT chk_payment_alloc_non_neg    CHECK (late_fee_applied >= 0 AND interest_applied >= 0 AND principal_applied >= 0),
    CONSTRAINT chk_payment_alloc_pos_total  CHECK (late_fee_applied + interest_applied + principal_applied > 0)
);

CREATE INDEX idx_payment_allocations_payment     ON payment_allocations (payment_id);
CREATE INDEX idx_payment_allocations_installment ON payment_allocations (installment_id);

-- -----------------------------------------------------------------------------
-- 5. Immutable Financial Ledger (com.presty.ledger)
-- -----------------------------------------------------------------------------
CREATE TABLE ledger_entries (
    id                 UUID PRIMARY KEY,
    loan_id            UUID           NOT NULL,
    payment_id         UUID,
    installment_id     UUID,
    entry_type         VARCHAR(35)    NOT NULL,
    amount             NUMERIC(18, 4) NOT NULL,
    balance_after      NUMERIC(18, 4) NOT NULL,
    reference_entry_id UUID,
    notes              TEXT,
    created_by         UUID,
    created_at         TIMESTAMPTZ    NOT NULL DEFAULT NOW(),

    CONSTRAINT fk_ledger_loan            FOREIGN KEY (loan_id) REFERENCES loans (id),
    CONSTRAINT fk_ledger_payment         FOREIGN KEY (payment_id) REFERENCES payments (id),
    CONSTRAINT fk_ledger_installment     FOREIGN KEY (installment_id) REFERENCES installments (id),
    CONSTRAINT fk_ledger_reference_entry FOREIGN KEY (reference_entry_id) REFERENCES ledger_entries (id),
    CONSTRAINT fk_ledger_created_by      FOREIGN KEY (created_by) REFERENCES users (id),
    CONSTRAINT chk_ledger_amount_nonzero CHECK (amount <> 0),
    CONSTRAINT chk_ledger_balance_after  CHECK (balance_after >= 0),
    CONSTRAINT chk_ledger_entry_type     CHECK (entry_type IN (
        'DISBURSEMENT',
        'INTEREST_SCHEDULED',
        'PAYMENT_LATE_FEE',
        'PAYMENT_INTEREST',
        'PAYMENT_PRINCIPAL',
        'LATE_FEE_ACCRUED',
        'LATE_FEE_WAIVED',
        'REVERSAL_LATE_FEE',
        'REVERSAL_INTEREST',
        'REVERSAL_PRINCIPAL'
    ))
);

CREATE INDEX idx_ledger_entries_loan_created ON ledger_entries (loan_id, created_at);

-- -----------------------------------------------------------------------------
-- 6. Daily Delinquency & Late-Fee Accruals (com.presty.delinquency)
-- -----------------------------------------------------------------------------
CREATE TABLE late_fee_accruals (
    id                  UUID PRIMARY KEY,
    loan_id             UUID           NOT NULL,
    installment_id      UUID           NOT NULL,
    accrual_date        DATE           NOT NULL,
    base_overdue_amount NUMERIC(18, 4) NOT NULL,
    daily_rate          NUMERIC(8, 6)  NOT NULL,
    accrued_amount      NUMERIC(18, 4) NOT NULL,
    ledger_entry_id     UUID           NOT NULL,
    created_at          TIMESTAMPTZ    NOT NULL DEFAULT NOW(),

    CONSTRAINT uq_late_fee_accruals_inst_date UNIQUE (installment_id, accrual_date),
    CONSTRAINT fk_late_fee_accruals_loan      FOREIGN KEY (loan_id) REFERENCES loans (id),
    CONSTRAINT fk_late_fee_accruals_inst      FOREIGN KEY (installment_id) REFERENCES installments (id),
    CONSTRAINT fk_late_fee_accruals_ledger    FOREIGN KEY (ledger_entry_id) REFERENCES ledger_entries (id),
    CONSTRAINT chk_late_fee_accruals_pos      CHECK (base_overdue_amount > 0 AND daily_rate > 0 AND accrued_amount > 0)
);

CREATE INDEX idx_late_fee_accruals_loan_date ON late_fee_accruals (loan_id, accrual_date);

-- -----------------------------------------------------------------------------
-- 7. HTTP Idempotency Store (com.presty.shared)
-- -----------------------------------------------------------------------------
CREATE TABLE idempotency_keys (
    idempotency_key VARCHAR(128) NOT NULL,
    user_id         UUID         NOT NULL,
    endpoint        VARCHAR(160) NOT NULL,
    request_hash    VARCHAR(64)  NOT NULL,
    response_status INT          NOT NULL,
    response_body   TEXT,
    created_at      TIMESTAMPTZ  NOT NULL DEFAULT NOW(),

    PRIMARY KEY (idempotency_key, user_id, endpoint),
    CONSTRAINT fk_idempotency_keys_user FOREIGN KEY (user_id) REFERENCES users (id)
);

CREATE INDEX idx_idempotency_keys_created_at ON idempotency_keys (created_at);
