-- =====================================================================
-- V1: Identity, company, documents, approvals, notifications, audit
-- Friends Business Network
-- =====================================================================

-- ---------- USERS & ROLES ----------
CREATE TABLE users (
    id                      UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    full_name               VARCHAR(150) NOT NULL,
    email                   VARCHAR(255) NOT NULL,
    phone                   VARCHAR(20),
    password_hash           VARCHAR(100) NOT NULL,
    status                  VARCHAR(30)  NOT NULL DEFAULT 'PENDING_ACTIVATION'
                            CHECK (status IN ('PENDING_ACTIVATION','ACTIVE','SUSPENDED','DISABLED')),
    failed_login_attempts   INT NOT NULL DEFAULT 0 CHECK (failed_login_attempts >= 0),
    locked_until            TIMESTAMPTZ,
    last_login_at           TIMESTAMPTZ,
    suspension_reason       TEXT,
    version                 BIGINT NOT NULL DEFAULT 0,
    created_at              TIMESTAMPTZ NOT NULL DEFAULT now(),
    updated_at              TIMESTAMPTZ NOT NULL DEFAULT now()
);
CREATE UNIQUE INDEX ux_users_email_lower ON users (lower(email));
CREATE UNIQUE INDEX ux_users_phone ON users (phone) WHERE phone IS NOT NULL;

CREATE TABLE roles (
    id          UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    role_name   VARCHAR(30) NOT NULL UNIQUE
                CHECK (role_name IN ('SUPER_ADMIN','ADMIN','SHAREHOLDER','WORKER','CUSTOMER','ACCOUNTANT')),
    description VARCHAR(255)
);

CREATE TABLE user_roles (
    id          UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    user_id     UUID NOT NULL REFERENCES users(id) ON DELETE CASCADE,
    role_id     UUID NOT NULL REFERENCES roles(id),
    assigned_by UUID REFERENCES users(id),
    assigned_at TIMESTAMPTZ NOT NULL DEFAULT now(),
    CONSTRAINT uq_user_roles UNIQUE (user_id, role_id)
);
CREATE INDEX ix_user_roles_user ON user_roles(user_id);

CREATE TABLE refresh_tokens (
    id           UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    user_id      UUID NOT NULL REFERENCES users(id) ON DELETE CASCADE,
    token_hash   CHAR(64) NOT NULL UNIQUE,
    family_id    UUID NOT NULL,
    issued_at    TIMESTAMPTZ NOT NULL DEFAULT now(),
    expires_at   TIMESTAMPTZ NOT NULL,
    revoked_at   TIMESTAMPTZ,
    revoke_reason VARCHAR(50),
    replaced_by  UUID REFERENCES refresh_tokens(id),
    ip_address   VARCHAR(64),
    user_agent   VARCHAR(512)
);
CREATE INDEX ix_refresh_tokens_user ON refresh_tokens(user_id);
CREATE INDEX ix_refresh_tokens_family ON refresh_tokens(family_id);

-- Single-use tokens for account activation and password reset (only hashes stored)
CREATE TABLE user_tokens (
    id          UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    user_id     UUID NOT NULL REFERENCES users(id) ON DELETE CASCADE,
    token_hash  CHAR(64) NOT NULL UNIQUE,
    purpose     VARCHAR(30) NOT NULL CHECK (purpose IN ('ACTIVATION','PASSWORD_RESET')),
    expires_at  TIMESTAMPTZ NOT NULL,
    used_at     TIMESTAMPTZ,
    created_at  TIMESTAMPTZ NOT NULL DEFAULT now()
);

CREATE TABLE login_history (
    id             UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    user_id        UUID REFERENCES users(id) ON DELETE SET NULL,
    email          VARCHAR(255) NOT NULL,
    success        BOOLEAN NOT NULL,
    failure_reason VARCHAR(100),
    ip_address     VARCHAR(64),
    user_agent     VARCHAR(512),
    created_at     TIMESTAMPTZ NOT NULL DEFAULT now()
);
CREATE INDEX ix_login_history_user ON login_history(user_id, created_at DESC);

-- ---------- COMPANY ----------
CREATE TABLE company (
    id                  UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    company_name        VARCHAR(200) NOT NULL,
    cin                 VARCHAR(21) UNIQUE,
    pan                 VARCHAR(10),
    gst_number          VARCHAR(15),
    registered_address  TEXT,
    incorporation_date  DATE,
    authorized_capital  NUMERIC(19,2) CHECK (authorized_capital IS NULL OR authorized_capital >= 0),
    status              VARCHAR(30) NOT NULL DEFAULT 'ACTIVE'
                        CHECK (status IN ('PROPOSED','INCORPORATION_PENDING','ACTIVE','DORMANT','STRUCK_OFF')),
    version             BIGINT NOT NULL DEFAULT 0,
    created_at          TIMESTAMPTZ NOT NULL DEFAULT now(),
    updated_at          TIMESTAMPTZ NOT NULL DEFAULT now()
);

CREATE TABLE system_settings (
    setting_key   VARCHAR(100) PRIMARY KEY,
    setting_value VARCHAR(500) NOT NULL,
    description   VARCHAR(500),
    updated_by    UUID REFERENCES users(id),
    updated_at    TIMESTAMPTZ NOT NULL DEFAULT now()
);

-- ---------- DOCUMENTS (versioned; file bytes in MinIO / local storage, never in DB) ----------
CREATE TABLE documents (
    id                    UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    document_group_id     UUID NOT NULL,
    version_number        INT NOT NULL CHECK (version_number >= 1),
    is_latest             BOOLEAN NOT NULL DEFAULT TRUE,
    uploaded_by           UUID NOT NULL REFERENCES users(id),
    document_type         VARCHAR(50) NOT NULL CHECK (document_type IN (
                            'CERTIFICATE_OF_INCORPORATION','MEMORANDUM_OF_ASSOCIATION','ARTICLES_OF_ASSOCIATION',
                            'SHAREHOLDER_AGREEMENT','SHARE_CERTIFICATE','SHARE_ALLOTMENT_RECORD','SHARE_TRANSFER_RECORD',
                            'BOARD_RESOLUTION','SHAREHOLDER_RESOLUTION','ASSET_PURCHASE_INVOICE','VEHICLE_RC',
                            'VEHICLE_INSURANCE','RENTAL_AGREEMENT','EMPLOYMENT_AGREEMENT','TAX_DOCUMENT','GST_DOCUMENT',
                            'BANK_STATEMENT','QUOTATION','RECEIPT','WORK_PROOF','COMPLAINT_EVIDENCE','FINANCIAL_REPORT',
                            'INVOICE','OTHER')),
    document_name         VARCHAR(255) NOT NULL,
    file_key              VARCHAR(500) NOT NULL,
    content_type          VARCHAR(100) NOT NULL,
    size_bytes            BIGINT NOT NULL CHECK (size_bytes >= 0),
    sha256                CHAR(64) NOT NULL,
    reference_type        VARCHAR(50),
    reference_id          UUID,
    access_level          VARCHAR(30) NOT NULL DEFAULT 'ADMINS'
                          CHECK (access_level IN ('ALL_INTERNAL','SHAREHOLDERS','ADMINS','OWNER_ONLY')),
    owner_user_id         UUID REFERENCES users(id),
    issue_date            DATE,
    expiry_date           DATE,
    verification_status   VARCHAR(20) NOT NULL DEFAULT 'UNVERIFIED'
                          CHECK (verification_status IN ('UNVERIFIED','VERIFIED','REJECTED')),
    verified_by           UUID REFERENCES users(id),
    verified_at           TIMESTAMPTZ,
    verification_notes    TEXT,
    signature_status      VARCHAR(20) NOT NULL DEFAULT 'NOT_SIGNED'
                          CHECK (signature_status IN ('NOT_SIGNED','SIGNATURE_REQUESTED','SIGNED_EXTERNALLY')),
    signature_reference   VARCHAR(255),
    uploaded_at           TIMESTAMPTZ NOT NULL DEFAULT now(),
    CONSTRAINT uq_document_version UNIQUE (document_group_id, version_number)
);
CREATE INDEX ix_documents_reference ON documents(reference_type, reference_id);
CREATE INDEX ix_documents_type ON documents(document_type) WHERE is_latest;
CREATE INDEX ix_documents_expiry ON documents(expiry_date) WHERE is_latest AND expiry_date IS NOT NULL;

-- ---------- APPROVALS & VOTING ----------
-- Configurable internal approval policy per decision type.
CREATE TABLE approval_policies (
    id                           UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    decision_type                VARCHAR(40) NOT NULL UNIQUE,
    required_percentage          NUMERIC(5,2) NOT NULL CHECK (required_percentage > 0 AND required_percentage <= 100),
    delegated_limit              NUMERIC(19,2) CHECK (delegated_limit IS NULL OR delegated_limit >= 0),
    voting_period_days           INT NOT NULL DEFAULT 7 CHECK (voting_period_days BETWEEN 1 AND 90),
    requires_board_resolution    BOOLEAN NOT NULL DEFAULT FALSE,
    requires_shareholder_resolution BOOLEAN NOT NULL DEFAULT FALSE,
    statutory_note               TEXT,
    description                  VARCHAR(500),
    updated_by                   UUID REFERENCES users(id),
    updated_at                   TIMESTAMPTZ NOT NULL DEFAULT now()
);

CREATE TABLE approvals (
    id                           UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    approval_type                VARCHAR(40) NOT NULL CHECK (approval_type IN (
                                   'BUSINESS_PROPOSAL','EXPENSE','ASSET_PURCHASE','SHARE_ALLOTMENT','SHARE_TRANSFER',
                                   'SHARE_CANCELLATION','PROFIT_DISTRIBUTION','JOURNAL_CORRECTION','GENERAL')),
    reference_id                 UUID NOT NULL,
    title                        VARCHAR(255) NOT NULL,
    description                  TEXT,
    amount                       NUMERIC(19,2),
    requested_by                 UUID NOT NULL REFERENCES users(id),
    required_percentage          NUMERIC(5,2) NOT NULL CHECK (required_percentage > 0 AND required_percentage <= 100),
    current_approval_percentage  NUMERIC(9,4) NOT NULL DEFAULT 0,
    current_rejection_percentage NUMERIC(9,4) NOT NULL DEFAULT 0,
    record_date                  TIMESTAMPTZ NOT NULL,
    deadline                     TIMESTAMPTZ NOT NULL,
    status                       VARCHAR(20) NOT NULL DEFAULT 'PENDING'
                                 CHECK (status IN ('PENDING','APPROVED','REJECTED','EXPIRED','CANCELLED')),
    statutory_note               TEXT,
    version                      BIGINT NOT NULL DEFAULT 0,
    created_at                   TIMESTAMPTZ NOT NULL DEFAULT now(),
    completed_at                 TIMESTAMPTZ,
    CHECK (deadline > record_date)
);
CREATE UNIQUE INDEX ux_approvals_pending_reference ON approvals(approval_type, reference_id) WHERE status = 'PENDING';
CREATE INDEX ix_approvals_status ON approvals(status, created_at DESC);

-- Voting power snapshot taken at the record date (from legally recorded voting shares).
CREATE TABLE approval_eligible_voters (
    id             UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    approval_id    UUID NOT NULL REFERENCES approvals(id),
    shareholder_id UUID NOT NULL,           -- FK added in V2
    voting_shares  BIGINT NOT NULL CHECK (voting_shares > 0),
    voting_power   NUMERIC(9,6) NOT NULL CHECK (voting_power > 0 AND voting_power <= 100),
    CONSTRAINT uq_eligible_voter UNIQUE (approval_id, shareholder_id)
);

CREATE TABLE votes (
    id             UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    approval_id    UUID NOT NULL REFERENCES approvals(id),
    shareholder_id UUID NOT NULL,           -- FK added in V2
    voting_shares  BIGINT NOT NULL CHECK (voting_shares > 0),
    voting_power   NUMERIC(9,6) NOT NULL CHECK (voting_power > 0 AND voting_power <= 100),
    vote_choice    VARCHAR(10) NOT NULL CHECK (vote_choice IN ('APPROVE','REJECT','ABSTAIN')),
    comment        TEXT,
    ip_address     VARCHAR(64),
    voted_at       TIMESTAMPTZ NOT NULL DEFAULT now(),
    CONSTRAINT uq_vote_once UNIQUE (approval_id, shareholder_id)
);

CREATE TABLE approval_history (
    id            UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    approval_id   UUID NOT NULL REFERENCES approvals(id),
    action        VARCHAR(40) NOT NULL,
    from_status   VARCHAR(20),
    to_status     VARCHAR(20),
    actor_user_id UUID REFERENCES users(id),
    details       TEXT,
    created_at    TIMESTAMPTZ NOT NULL DEFAULT now()
);
CREATE INDEX ix_approval_history_approval ON approval_history(approval_id, created_at);

-- ---------- NOTIFICATIONS ----------
CREATE TABLE notifications (
    id                UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    user_id           UUID NOT NULL REFERENCES users(id) ON DELETE CASCADE,
    title             VARCHAR(200) NOT NULL,
    message           TEXT NOT NULL,
    notification_type VARCHAR(40) NOT NULL,
    link              VARCHAR(500),
    is_read           BOOLEAN NOT NULL DEFAULT FALSE,
    read_at           TIMESTAMPTZ,
    created_at        TIMESTAMPTZ NOT NULL DEFAULT now()
);
CREATE INDEX ix_notifications_user ON notifications(user_id, is_read, created_at DESC);

-- ---------- AUDIT (append-only) ----------
CREATE TABLE audit_logs (
    id           UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    user_id      UUID REFERENCES users(id),
    action       VARCHAR(80) NOT NULL,
    entity_type  VARCHAR(60) NOT NULL,
    entity_id    UUID,
    old_values   JSONB,
    new_values   JSONB,
    ip_address   VARCHAR(64),
    user_agent   VARCHAR(512),
    created_at   TIMESTAMPTZ NOT NULL DEFAULT now()
);
CREATE INDEX ix_audit_entity ON audit_logs(entity_type, entity_id);
CREATE INDEX ix_audit_user ON audit_logs(user_id, created_at DESC);
CREATE INDEX ix_audit_created ON audit_logs(created_at DESC);
