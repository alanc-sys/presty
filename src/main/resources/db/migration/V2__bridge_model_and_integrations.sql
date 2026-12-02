-- =============================================================================
-- Presty Schema Migration (V2): Hybrid Bridge Model & Integration Foundations
-- 1. Global identity profile + admin global ban (moves borrower KYC to lender)
-- 2. Lender approval lifecycle, invite codes, opt-in Bridge directory, min score
-- 3. Per-lender borrower verification lifecycle (PENDING_VERIFICATION / REJECTED
--    cooldown / origin tracking)
-- 4. External BCRA Central de Deudores cache (creditprofile)
-- 5. Async AI receipt OCR assistant table (payment)
-- 6. Event-driven notification delivery log (notification)
-- =============================================================================

-- -----------------------------------------------------------------------------
-- 1. Identity: Global Account Lifecycle & Reusable Documentary Profile
-- -----------------------------------------------------------------------------
UPDATE users
SET status = 'ACTIVE'
WHERE status IN ('PENDING_KYC', 'VERIFIED', 'REJECTED');

ALTER TABLE users
    DROP CONSTRAINT chk_users_status,
    DROP CONSTRAINT fk_users_verified_by,
    DROP COLUMN kyc_rejection_reason,
    DROP COLUMN verified_by,
    DROP COLUMN verified_at,
    ADD COLUMN profile_completed_at TIMESTAMPTZ,
    ADD COLUMN ban_reason           TEXT,
    ADD COLUMN banned_at            TIMESTAMPTZ,
    ADD COLUMN banned_by            UUID,
    ADD CONSTRAINT fk_users_banned_by FOREIGN KEY (banned_by) REFERENCES users (id),
    ADD CONSTRAINT chk_users_status   CHECK (status IN ('ACTIVE', 'SUSPENDED', 'BANNED'));

-- -----------------------------------------------------------------------------
-- 2. Lender: Admin Approval Lifecycle, Invite Code & Opt-In Bridge Directory
-- -----------------------------------------------------------------------------
ALTER TABLE lenders
    ADD COLUMN approval_status         VARCHAR(25) NOT NULL DEFAULT 'PENDING_APPROVAL',
    ADD COLUMN approved_by             UUID,
    ADD COLUMN approved_at             TIMESTAMPTZ,
    ADD COLUMN rejection_reason        TEXT,
    ADD COLUMN invite_code             VARCHAR(32),
    ADD COLUMN accepts_public_requests BOOLEAN     NOT NULL DEFAULT FALSE,
    ADD COLUMN description             TEXT,
    ADD COLUMN updated_at              TIMESTAMPTZ NOT NULL DEFAULT NOW(),
    ADD CONSTRAINT fk_lenders_approved_by     FOREIGN KEY (approved_by) REFERENCES users (id),
    ADD CONSTRAINT uq_lenders_invite_code     UNIQUE (invite_code),
    ADD CONSTRAINT chk_lenders_approval_state CHECK (
        approval_status IN ('PENDING_APPROVAL', 'APPROVED', 'REJECTED', 'SUSPENDED')
    );

-- Existing pre-V2 active lenders default to APPROVED
UPDATE lenders
SET approval_status = 'APPROVED'
WHERE active = TRUE;

CREATE INDEX idx_lenders_approval_status
    ON lenders (approval_status);

CREATE INDEX idx_lenders_public_directory
    ON lenders (id)
    WHERE approval_status = 'APPROVED' AND active = TRUE AND accepts_public_requests = TRUE;

ALTER TABLE lender_settings
    ADD COLUMN min_credit_score INT,
    ADD CONSTRAINT chk_lender_settings_min_score CHECK (
        min_credit_score IS NULL OR (min_credit_score >= 0 AND min_credit_score <= 1000)
    );

-- -----------------------------------------------------------------------------
-- 3. Lender-Borrower Relationships: Per-Lender Verification & Bridge Guardrails
-- -----------------------------------------------------------------------------
ALTER TABLE lender_borrowers
    DROP CONSTRAINT chk_lender_borrowers_status,
    ADD COLUMN origin          VARCHAR(20) NOT NULL DEFAULT 'DIRECT',
    ADD COLUMN verified_at     TIMESTAMPTZ,
    ADD COLUMN verified_by     UUID,
    ADD COLUMN rejected_reason TEXT,
    ADD COLUMN rejected_at     TIMESTAMPTZ,
    ADD COLUMN cooldown_until  TIMESTAMPTZ,
    ADD CONSTRAINT fk_lender_borrowers_verified_by FOREIGN KEY (verified_by) REFERENCES users (id),
    ADD CONSTRAINT chk_lender_borrowers_status     CHECK (
        status IN ('PENDING_VERIFICATION', 'ACTIVE', 'REJECTED', 'BLOCKED')
    ),
    ADD CONSTRAINT chk_lender_borrowers_origin     CHECK (
        origin IN ('DIRECT', 'INVITE_LINK', 'BRIDGE')
    );

CREATE INDEX idx_lender_borrowers_lender_status
    ON lender_borrowers (lender_id, status);

CREATE INDEX idx_lender_borrowers_borrower_pending
    ON lender_borrowers (borrower_user_id)
    WHERE status = 'PENDING_VERIFICATION';

-- -----------------------------------------------------------------------------
-- 4. External BCRA Credit Bureau Cache (com.presty.creditprofile)
-- -----------------------------------------------------------------------------
CREATE TABLE bcra_credit_reports (
    id                   UUID PRIMARY KEY,
    user_id              UUID           NOT NULL,
    cuit_cuil            VARCHAR(20)    NOT NULL,
    worst_situation      INT,
    total_debt_thousands NUMERIC(18, 4),
    bounced_checks_count INT            NOT NULL DEFAULT 0,
    entities_count       INT            NOT NULL DEFAULT 0,
    raw_payload_json     JSONB,
    fetch_status         VARCHAR(20)    NOT NULL,
    error_message        TEXT,
    fetched_at           TIMESTAMPTZ    NOT NULL DEFAULT NOW(),
    expires_at           TIMESTAMPTZ    NOT NULL,

    CONSTRAINT fk_bcra_reports_user   FOREIGN KEY (user_id) REFERENCES users (id),
    CONSTRAINT chk_bcra_situation     CHECK (worst_situation IS NULL OR (worst_situation BETWEEN 1 AND 6)),
    CONSTRAINT chk_bcra_non_neg       CHECK (
        (total_debt_thousands IS NULL OR total_debt_thousands >= 0)
        AND bounced_checks_count >= 0
        AND entities_count >= 0
    ),
    CONSTRAINT chk_bcra_fetch_status  CHECK (fetch_status IN ('SUCCESS', 'NOT_FOUND', 'UNAVAILABLE')),
    CONSTRAINT chk_bcra_expiry_order  CHECK (expires_at >= fetched_at)
);

CREATE INDEX idx_bcra_reports_user_fetched
    ON bcra_credit_reports (user_id, fetched_at DESC);

-- -----------------------------------------------------------------------------
-- 5. Async AI Receipt OCR Assistant (com.presty.payment)
-- -----------------------------------------------------------------------------
CREATE TABLE payment_receipt_analyses (
    id                       UUID PRIMARY KEY,
    payment_id               UUID           NOT NULL,
    status                   VARCHAR(20)    NOT NULL DEFAULT 'PENDING',
    extracted_amount         NUMERIC(18, 4),
    extracted_payment_date   DATE,
    extracted_reference_code VARCHAR(120),
    extracted_destination    VARCHAR(120),
    confidence_score         NUMERIC(5, 4),
    amount_matches           BOOLEAN,
    duplicate_reference_flag BOOLEAN        NOT NULL DEFAULT FALSE,
    raw_extraction_json      JSONB,
    error_message            TEXT,
    analyzed_at              TIMESTAMPTZ,
    created_at               TIMESTAMPTZ    NOT NULL DEFAULT NOW(),
    updated_at               TIMESTAMPTZ    NOT NULL DEFAULT NOW(),

    CONSTRAINT uq_payment_receipt_analyses_payment UNIQUE (payment_id),
    CONSTRAINT fk_payment_receipt_analyses_payment FOREIGN KEY (payment_id) REFERENCES payments (id),
    CONSTRAINT chk_payment_receipt_ocr_status      CHECK (status IN ('PENDING', 'COMPLETED', 'FAILED')),
    CONSTRAINT chk_payment_receipt_ocr_amount      CHECK (extracted_amount IS NULL OR extracted_amount > 0),
    CONSTRAINT chk_payment_receipt_ocr_confidence  CHECK (
        confidence_score IS NULL OR (confidence_score >= 0 AND confidence_score <= 1)
    )
);

CREATE INDEX idx_payment_receipt_ocr_ref
    ON payment_receipt_analyses (extracted_reference_code)
    WHERE extracted_reference_code IS NOT NULL;

-- -----------------------------------------------------------------------------
-- 6. Event-Driven Notification Deliveries (com.presty.notification)
-- -----------------------------------------------------------------------------
CREATE TABLE notification_deliveries (
    id                  UUID PRIMARY KEY,
    recipient_user_id   UUID         NOT NULL,
    channel             VARCHAR(20)  NOT NULL,
    event_type          VARCHAR(60)  NOT NULL,
    deduplication_key   VARCHAR(160) NOT NULL,
    destination         VARCHAR(255) NOT NULL,
    payload_json        JSONB        NOT NULL,
    status              VARCHAR(20)  NOT NULL DEFAULT 'PENDING',
    provider_message_id VARCHAR(160),
    attempt_count       INT          NOT NULL DEFAULT 0,
    last_error          TEXT,
    sent_at             TIMESTAMPTZ,
    created_at          TIMESTAMPTZ  NOT NULL DEFAULT NOW(),
    updated_at          TIMESTAMPTZ  NOT NULL DEFAULT NOW(),

    CONSTRAINT uq_notification_dedup     UNIQUE (deduplication_key),
    CONSTRAINT fk_notification_recipient FOREIGN KEY (recipient_user_id) REFERENCES users (id),
    CONSTRAINT chk_notification_channel  CHECK (channel IN ('WHATSAPP', 'EMAIL')),
    CONSTRAINT chk_notification_status   CHECK (status IN ('PENDING', 'SENT', 'FAILED', 'SKIPPED')),
    CONSTRAINT chk_notification_attempts CHECK (attempt_count >= 0)
);

CREATE INDEX idx_notification_status_created
    ON notification_deliveries (status, created_at);
