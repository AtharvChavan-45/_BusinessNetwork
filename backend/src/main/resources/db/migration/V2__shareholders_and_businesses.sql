-- =====================================================================
-- V2: Shareholders, share register, investments, businesses, proposals
-- Ownership is derived ONLY from recorded share transactions (share register).
-- Investments (money received) are recorded separately and never change ownership.
-- =====================================================================

CREATE TABLE share_classes (
    id               UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    company_id       UUID NOT NULL REFERENCES company(id),
    class_name       VARCHAR(60) NOT NULL,
    face_value       NUMERIC(19,2) NOT NULL CHECK (face_value > 0),
    voting_rights    BOOLEAN NOT NULL DEFAULT TRUE,
    dividend_rights  BOOLEAN NOT NULL DEFAULT TRUE,
    authorized_shares BIGINT CHECK (authorized_shares IS NULL OR authorized_shares > 0),
    created_at       TIMESTAMPTZ NOT NULL DEFAULT now(),
    CONSTRAINT uq_share_class UNIQUE (company_id, class_name)
);

CREATE TABLE shareholders (
    id                UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    company_id        UUID NOT NULL REFERENCES company(id),
    user_id           UUID NOT NULL UNIQUE REFERENCES users(id),
    shareholder_code  VARCHAR(20) NOT NULL UNIQUE,
    shareholder_type  VARCHAR(20) NOT NULL DEFAULT 'INDIVIDUAL' CHECK (shareholder_type IN ('INDIVIDUAL','CORPORATE')),
    pan_encrypted     VARCHAR(255),
    address           TEXT,
    joined_at         DATE NOT NULL,
    status            VARCHAR(20) NOT NULL DEFAULT 'ACTIVE' CHECK (status IN ('PENDING','ACTIVE','EXIT_REQUESTED','EXITED')),
    version           BIGINT NOT NULL DEFAULT 0,
    created_at        TIMESTAMPTZ NOT NULL DEFAULT now(),
    updated_at        TIMESTAMPTZ NOT NULL DEFAULT now()
);

ALTER TABLE approval_eligible_voters ADD CONSTRAINT fk_aev_shareholder FOREIGN KEY (shareholder_id) REFERENCES shareholders(id);
ALTER TABLE votes ADD CONSTRAINT fk_votes_shareholder FOREIGN KEY (shareholder_id) REFERENCES shareholders(id);
CREATE INDEX ix_votes_shareholder ON votes(shareholder_id);

-- Money received from / owed to a shareholder. Never changes ownership by itself.
CREATE TABLE investments (
    id                 UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    shareholder_id     UUID NOT NULL REFERENCES shareholders(id),
    investment_type    VARCHAR(30) NOT NULL CHECK (investment_type IN (
                         'SHARE_APPLICATION_MONEY','SHARE_CAPITAL','SECURITIES_PREMIUM','SHAREHOLDER_LOAN',
                         'ADDITIONAL_CAPITAL_PENDING_ALLOTMENT')),
    amount             NUMERIC(19,2) NOT NULL CHECK (amount > 0),
    payment_method     VARCHAR(20) NOT NULL CHECK (payment_method IN ('CASH','UPI','BANK_TRANSFER','CHEQUE')),
    payment_reference  VARCHAR(100),
    investment_date    TIMESTAMPTZ NOT NULL,
    transaction_id     UUID,             -- FK added in V5 (financial transactions)
    status             VARCHAR(30) NOT NULL DEFAULT 'RECEIVED'
                       CHECK (status IN ('RECEIVED','PENDING_ALLOTMENT','ALLOTTED','REFUNDED','LOAN_OUTSTANDING','LOAN_REPAID')),
    notes              TEXT,
    recorded_by        UUID NOT NULL REFERENCES users(id),
    created_at         TIMESTAMPTZ NOT NULL DEFAULT now(),
    updated_at         TIMESTAMPTZ NOT NULL DEFAULT now(),
    version            BIGINT NOT NULL DEFAULT 0
);
CREATE INDEX ix_investments_shareholder ON investments(shareholder_id);

CREATE TABLE share_transfers (
    id                    UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    from_shareholder_id   UUID NOT NULL REFERENCES shareholders(id),
    to_shareholder_id     UUID NOT NULL REFERENCES shareholders(id),
    share_class_id        UUID NOT NULL REFERENCES share_classes(id),
    number_of_shares      BIGINT NOT NULL CHECK (number_of_shares > 0),
    transfer_date         DATE,
    consideration_amount  NUMERIC(19,2) NOT NULL CHECK (consideration_amount >= 0),
    approval_id           UUID REFERENCES approvals(id),
    instrument_document_id UUID REFERENCES documents(id),     -- e.g. executed transfer deed (SH-4)
    stamp_duty_paid       BOOLEAN NOT NULL DEFAULT FALSE,
    requested_by          UUID NOT NULL REFERENCES users(id),
    recorded_by           UUID REFERENCES users(id),
    status                VARCHAR(20) NOT NULL DEFAULT 'PENDING_APPROVAL'
                          CHECK (status IN ('PENDING_APPROVAL','APPROVED','RECORDED','REJECTED','CANCELLED')),
    notes                 TEXT,
    version               BIGINT NOT NULL DEFAULT 0,
    created_at            TIMESTAMPTZ NOT NULL DEFAULT now(),
    CHECK (from_shareholder_id <> to_shareholder_id)
);

-- The share register ledger. Holdings = sum of RECORDED movements up to an effective date.
CREATE TABLE share_transactions (
    id                     UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    shareholder_id         UUID NOT NULL REFERENCES shareholders(id),
    share_class_id         UUID NOT NULL REFERENCES share_classes(id),
    transaction_type       VARCHAR(20) NOT NULL CHECK (transaction_type IN ('ALLOTMENT','TRANSFER_IN','TRANSFER_OUT','CANCELLATION')),
    number_of_shares       BIGINT NOT NULL CHECK (number_of_shares > 0),
    price_per_share        NUMERIC(19,2) NOT NULL CHECK (price_per_share >= 0),
    amount                 NUMERIC(19,2) NOT NULL CHECK (amount >= 0),
    transaction_date       TIMESTAMPTZ NOT NULL DEFAULT now(),
    effective_date         DATE,
    approval_id            UUID REFERENCES approvals(id),
    investment_id          UUID REFERENCES investments(id),
    share_transfer_id      UUID REFERENCES share_transfers(id),
    resolution_document_id UUID REFERENCES documents(id),
    certificate_number     VARCHAR(50),
    distinctive_from       BIGINT,
    distinctive_to         BIGINT,
    status                 VARCHAR(20) NOT NULL DEFAULT 'PENDING_APPROVAL'
                           CHECK (status IN ('PENDING_APPROVAL','APPROVED','RECORDED','REJECTED','CANCELLED')),
    requested_by           UUID NOT NULL REFERENCES users(id),
    recorded_by            UUID REFERENCES users(id),
    notes                  TEXT,
    version                BIGINT NOT NULL DEFAULT 0,
    created_at             TIMESTAMPTZ NOT NULL DEFAULT now(),
    CHECK (status <> 'RECORDED' OR (effective_date IS NOT NULL AND recorded_by IS NOT NULL)),
    CHECK (distinctive_from IS NULL OR distinctive_to >= distinctive_from)
);
CREATE INDEX ix_share_tx_holder ON share_transactions(shareholder_id, share_class_id, effective_date) WHERE status = 'RECORDED';
CREATE UNIQUE INDEX ux_share_tx_certificate ON share_transactions(certificate_number) WHERE certificate_number IS NOT NULL;

-- Point-in-time holding snapshots maintained from the ledger (effective dated, never edited directly).
CREATE TABLE shareholdings (
    id                          UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    shareholder_id              UUID NOT NULL REFERENCES shareholders(id),
    share_class_id              UUID NOT NULL REFERENCES share_classes(id),
    number_of_shares            BIGINT NOT NULL CHECK (number_of_shares >= 0),
    issue_price                 NUMERIC(19,2),
    effective_from              DATE NOT NULL,
    effective_to                DATE,
    status                      VARCHAR(20) NOT NULL DEFAULT 'CURRENT' CHECK (status IN ('CURRENT','HISTORICAL')),
    source_share_transaction_id UUID NOT NULL REFERENCES share_transactions(id),
    created_at                  TIMESTAMPTZ NOT NULL DEFAULT now(),
    -- effective_to = effective_from - 1 marks a row superseded on the same day it became effective
    CHECK (effective_to IS NULL OR effective_to >= effective_from - 1)
);
CREATE UNIQUE INDEX ux_shareholding_current ON shareholdings(shareholder_id, share_class_id) WHERE status = 'CURRENT';
CREATE INDEX ix_shareholdings_dates ON shareholdings(share_class_id, effective_from, effective_to);

CREATE TABLE shareholder_agreements (
    id              UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    agreement_name  VARCHAR(200) NOT NULL,
    version_number  INT NOT NULL CHECK (version_number >= 1),
    document_id     UUID REFERENCES documents(id),
    effective_date  DATE NOT NULL,
    expiry_date     DATE,
    uploaded_by     UUID NOT NULL REFERENCES users(id),
    approval_status VARCHAR(20) NOT NULL DEFAULT 'DRAFT' CHECK (approval_status IN ('DRAFT','PENDING_SIGNATURES','EXECUTED','SUPERSEDED')),
    created_at      TIMESTAMPTZ NOT NULL DEFAULT now(),
    CONSTRAINT uq_agreement_version UNIQUE (agreement_name, version_number)
);

CREATE TABLE shareholder_exit_requests (
    id              UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    shareholder_id  UUID NOT NULL REFERENCES shareholders(id),
    reason          TEXT NOT NULL,
    proposed_exit_route VARCHAR(30) NOT NULL CHECK (proposed_exit_route IN ('TRANSFER_TO_EXISTING','TRANSFER_TO_NEW','BUYBACK','OTHER')),
    status          VARCHAR(20) NOT NULL DEFAULT 'REQUESTED' CHECK (status IN ('REQUESTED','UNDER_REVIEW','COMPLETED','REJECTED','WITHDRAWN')),
    resolution_notes TEXT,
    reviewed_by     UUID REFERENCES users(id),
    created_at      TIMESTAMPTZ NOT NULL DEFAULT now(),
    updated_at      TIMESTAMPTZ NOT NULL DEFAULT now()
);
CREATE UNIQUE INDEX ux_exit_open ON shareholder_exit_requests(shareholder_id) WHERE status IN ('REQUESTED','UNDER_REVIEW');

-- ---------- BUSINESSES ----------
CREATE TABLE business_categories (
    id          UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    name        VARCHAR(100) NOT NULL UNIQUE,
    description VARCHAR(500),
    created_at  TIMESTAMPTZ NOT NULL DEFAULT now()
);

CREATE TABLE business_proposals (
    id                   UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    proposed_by          UUID NOT NULL REFERENCES shareholders(id),
    business_name        VARCHAR(150) NOT NULL,
    business_category    VARCHAR(100) NOT NULL,
    description          TEXT NOT NULL,
    estimated_investment NUMERIC(19,2) NOT NULL CHECK (estimated_investment >= 0),
    expected_revenue     NUMERIC(19,2) NOT NULL CHECK (expected_revenue >= 0),
    expected_expenses    NUMERIC(19,2) NOT NULL CHECK (expected_expenses >= 0),
    approval_id          UUID REFERENCES approvals(id),
    approved_business_id UUID,  -- FK below
    status               VARCHAR(20) NOT NULL DEFAULT 'VOTING'
                         CHECK (status IN ('DRAFT','VOTING','APPROVED','REJECTED','EXPIRED','ESTABLISHED','WITHDRAWN')),
    version              BIGINT NOT NULL DEFAULT 0,
    created_at           TIMESTAMPTZ NOT NULL DEFAULT now(),
    updated_at           TIMESTAMPTZ NOT NULL DEFAULT now()
);

CREATE TABLE businesses (
    id                UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    company_id        UUID NOT NULL REFERENCES company(id),
    business_name     VARCHAR(150) NOT NULL UNIQUE,
    business_category VARCHAR(100) NOT NULL,
    description       TEXT,
    start_date        DATE,
    initial_budget    NUMERIC(19,2) CHECK (initial_budget IS NULL OR initial_budget >= 0),
    proposal_id       UUID UNIQUE REFERENCES business_proposals(id),
    status            VARCHAR(20) NOT NULL DEFAULT 'ACTIVE' CHECK (status IN ('SETUP','ACTIVE','SUSPENDED','CLOSED')),
    image_url         VARCHAR(500),
    version           BIGINT NOT NULL DEFAULT 0,
    created_at        TIMESTAMPTZ NOT NULL DEFAULT now(),
    updated_at        TIMESTAMPTZ NOT NULL DEFAULT now()
);
ALTER TABLE business_proposals ADD CONSTRAINT fk_proposal_business FOREIGN KEY (approved_business_id) REFERENCES businesses(id);

CREATE TABLE business_discussions (
    id           UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    proposal_id  UUID NOT NULL REFERENCES business_proposals(id) ON DELETE CASCADE,
    title        VARCHAR(200) NOT NULL,
    created_by   UUID NOT NULL REFERENCES users(id),
    created_at   TIMESTAMPTZ NOT NULL DEFAULT now()
);

CREATE TABLE business_comments (
    id             UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    discussion_id  UUID NOT NULL REFERENCES business_discussions(id) ON DELETE CASCADE,
    user_id        UUID NOT NULL REFERENCES users(id),
    comment        TEXT NOT NULL CHECK (length(comment) BETWEEN 1 AND 5000),
    created_at     TIMESTAMPTZ NOT NULL DEFAULT now()
);
CREATE INDEX ix_comments_discussion ON business_comments(discussion_id, created_at);
