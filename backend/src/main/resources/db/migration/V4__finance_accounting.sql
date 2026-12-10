-- =====================================================================
-- V4: Double-entry accounting, transactions, payments, expenses,
--     periods, closing, profit distribution, refunds, complaints,
--     reconciliation, blockchain outbox/records
-- All money: NUMERIC(19,2). No floating point anywhere.
-- =====================================================================

CREATE TABLE chart_of_accounts (
    id             UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    company_id     UUID NOT NULL REFERENCES company(id),
    account_code   VARCHAR(10) NOT NULL,
    account_name   VARCHAR(150) NOT NULL,
    account_type   VARCHAR(20) NOT NULL CHECK (account_type IN ('ASSET','LIABILITY','EQUITY','REVENUE','EXPENSE')),
    normal_balance VARCHAR(6) NOT NULL CHECK (normal_balance IN ('DEBIT','CREDIT')),
    parent_id      UUID REFERENCES chart_of_accounts(id),
    is_system      BOOLEAN NOT NULL DEFAULT FALSE,
    is_active      BOOLEAN NOT NULL DEFAULT TRUE,
    created_at     TIMESTAMPTZ NOT NULL DEFAULT now(),
    CONSTRAINT uq_account_code UNIQUE (company_id, account_code)
);

-- Real-world money accounts (cash box, bank account, UPI collection), each mapped to a ledger account.
CREATE TABLE financial_accounts (
    id                       UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    company_id               UUID NOT NULL REFERENCES company(id),
    account_name             VARCHAR(150) NOT NULL UNIQUE,
    account_type             VARCHAR(20) NOT NULL CHECK (account_type IN ('CASH','BANK','UPI','PAYMENT_GATEWAY')),
    account_number_encrypted VARCHAR(255),
    account_number_last4     VARCHAR(4),
    bank_name                VARCHAR(100),
    ifsc                     VARCHAR(11),
    ledger_account_id        UUID NOT NULL REFERENCES chart_of_accounts(id),
    status                   VARCHAR(20) NOT NULL DEFAULT 'ACTIVE' CHECK (status IN ('ACTIVE','INACTIVE')),
    created_at               TIMESTAMPTZ NOT NULL DEFAULT now()
);

CREATE TABLE financial_periods (
    id                  UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    company_id          UUID NOT NULL REFERENCES company(id),
    period_name         VARCHAR(20) NOT NULL,
    start_date          DATE NOT NULL,
    end_date            DATE NOT NULL,
    total_revenue       NUMERIC(19,2) NOT NULL DEFAULT 0,
    total_expenses      NUMERIC(19,2) NOT NULL DEFAULT 0,
    salary_expense      NUMERIC(19,2) NOT NULL DEFAULT 0,
    maintenance_expense NUMERIC(19,2) NOT NULL DEFAULT 0,
    depreciation        NUMERIC(19,2) NOT NULL DEFAULT 0,
    tax_provision       NUMERIC(19,2) NOT NULL DEFAULT 0,
    reserve_amount      NUMERIC(19,2) NOT NULL DEFAULT 0,
    net_profit          NUMERIC(19,2) NOT NULL DEFAULT 0,
    distributable_profit NUMERIC(19,2) NOT NULL DEFAULT 0 CHECK (distributable_profit >= 0),
    status              VARCHAR(20) NOT NULL DEFAULT 'OPEN' CHECK (status IN ('OPEN','CLOSED')),
    closed_at           TIMESTAMPTZ,
    created_at          TIMESTAMPTZ NOT NULL DEFAULT now(),
    CONSTRAINT uq_period UNIQUE (company_id, start_date),
    CHECK (end_date >= start_date)
);

CREATE TABLE business_budgets (
    id                  UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    business_id         UUID NOT NULL REFERENCES businesses(id),
    financial_period_id UUID REFERENCES financial_periods(id),
    budget_name         VARCHAR(150) NOT NULL,
    allocated_amount    NUMERIC(19,2) NOT NULL CHECK (allocated_amount >= 0),
    approved_amount     NUMERIC(19,2) CHECK (approved_amount IS NULL OR approved_amount >= 0),
    used_amount         NUMERIC(19,2) NOT NULL DEFAULT 0 CHECK (used_amount >= 0),
    approval_id         UUID REFERENCES approvals(id),
    status              VARCHAR(20) NOT NULL DEFAULT 'DRAFT' CHECK (status IN ('DRAFT','PENDING_APPROVAL','APPROVED','REJECTED','CLOSED')),
    created_at          TIMESTAMPTZ NOT NULL DEFAULT now()
);

CREATE TABLE transactions (
    id                   UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    transaction_number   VARCHAR(30) NOT NULL UNIQUE,
    business_id          UUID REFERENCES businesses(id),
    account_id           UUID REFERENCES financial_accounts(id),
    transaction_type     VARCHAR(30) NOT NULL CHECK (transaction_type IN (
                           'INCOME','EXPENSE','SALARY','ASSET_PURCHASE','MAINTENANCE','CAPITAL_RECEIPT','SHAREHOLDER_LOAN',
                           'REFUND','DIVIDEND_PAYMENT','DEPRECIATION','TAX','ADJUSTMENT','REVERSAL')),
    direction            VARCHAR(4) NOT NULL CHECK (direction IN ('IN','OUT','NONE')),
    amount               NUMERIC(19,2) NOT NULL CHECK (amount > 0),
    payment_method       VARCHAR(20) NOT NULL CHECK (payment_method IN ('CASH','UPI','BANK_TRANSFER','CHEQUE','CARD','GATEWAY','NON_CASH')),
    reference_number     VARCHAR(100),
    category             VARCHAR(60),
    description          TEXT NOT NULL,
    source_type          VARCHAR(40),
    source_id            UUID,
    approval_id          UUID REFERENCES approvals(id),
    receipt_document_id  UUID REFERENCES documents(id),
    reversal_of_id       UUID UNIQUE REFERENCES transactions(id),
    created_by           UUID NOT NULL REFERENCES users(id),
    verified_by          UUID REFERENCES users(id),
    verified_at          TIMESTAMPTZ,
    transaction_date     TIMESTAMPTZ NOT NULL,
    status               VARCHAR(20) NOT NULL DEFAULT 'POSTED' CHECK (status IN ('POSTED')),
    created_at           TIMESTAMPTZ NOT NULL DEFAULT now(),
    CHECK (verified_by IS NULL OR verified_by <> created_by)
);
CREATE INDEX ix_transactions_date ON transactions(transaction_date DESC);
CREATE INDEX ix_transactions_business ON transactions(business_id, transaction_date DESC);
CREATE INDEX ix_transactions_source ON transactions(source_type, source_id);

ALTER TABLE investments ADD CONSTRAINT fk_investment_tx FOREIGN KEY (transaction_id) REFERENCES transactions(id);
ALTER TABLE salary_records ADD CONSTRAINT fk_salary_tx FOREIGN KEY (transaction_id) REFERENCES transactions(id);

CREATE TABLE journal_correction_requests (
    id                    UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    journal_entry_id      UUID NOT NULL,     -- FK below
    reason                TEXT NOT NULL,
    proposed_lines        JSONB NOT NULL,
    requested_by          UUID NOT NULL REFERENCES users(id),
    approval_id           UUID REFERENCES approvals(id),
    reversal_entry_id     UUID,
    replacement_entry_id  UUID,
    status                VARCHAR(20) NOT NULL DEFAULT 'PENDING_APPROVAL' CHECK (status IN ('PENDING_APPROVAL','APPROVED','APPLIED','REJECTED')),
    version               BIGINT NOT NULL DEFAULT 0,
    created_at            TIMESTAMPTZ NOT NULL DEFAULT now(),
    completed_at          TIMESTAMPTZ
);

CREATE TABLE journal_entries (
    id                    UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    company_id            UUID NOT NULL REFERENCES company(id),
    entry_number          VARCHAR(30) NOT NULL UNIQUE,
    transaction_id        UUID REFERENCES transactions(id),
    entry_date            DATE NOT NULL,
    description           TEXT NOT NULL,
    total_debit           NUMERIC(19,2) NOT NULL CHECK (total_debit > 0),
    total_credit          NUMERIC(19,2) NOT NULL CHECK (total_credit > 0),
    source_type           VARCHAR(40),
    source_id             UUID,
    reversal_of_entry_id  UUID UNIQUE REFERENCES journal_entries(id),
    correction_request_id UUID REFERENCES journal_correction_requests(id),
    created_by            UUID NOT NULL REFERENCES users(id),
    status                VARCHAR(20) NOT NULL DEFAULT 'POSTED' CHECK (status IN ('POSTED')),
    created_at            TIMESTAMPTZ NOT NULL DEFAULT now(),
    CONSTRAINT ck_journal_balanced CHECK (total_debit = total_credit)
);
CREATE INDEX ix_journal_entries_date ON journal_entries(entry_date);
CREATE INDEX ix_journal_entries_source ON journal_entries(source_type, source_id);

ALTER TABLE journal_correction_requests ADD CONSTRAINT fk_jcr_entry FOREIGN KEY (journal_entry_id) REFERENCES journal_entries(id);
ALTER TABLE journal_correction_requests ADD CONSTRAINT fk_jcr_reversal FOREIGN KEY (reversal_entry_id) REFERENCES journal_entries(id);
ALTER TABLE journal_correction_requests ADD CONSTRAINT fk_jcr_replacement FOREIGN KEY (replacement_entry_id) REFERENCES journal_entries(id);

CREATE TABLE journal_entry_lines (
    id               UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    journal_entry_id UUID NOT NULL REFERENCES journal_entries(id),
    account_id       UUID NOT NULL REFERENCES chart_of_accounts(id),
    business_id      UUID REFERENCES businesses(id),
    entry_type       VARCHAR(6) NOT NULL CHECK (entry_type IN ('DEBIT','CREDIT')),
    debit_amount     NUMERIC(19,2) NOT NULL DEFAULT 0 CHECK (debit_amount >= 0),
    credit_amount    NUMERIC(19,2) NOT NULL DEFAULT 0 CHECK (credit_amount >= 0),
    description      TEXT,
    CHECK ((entry_type = 'DEBIT'  AND debit_amount > 0 AND credit_amount = 0) OR
           (entry_type = 'CREDIT' AND credit_amount > 0 AND debit_amount = 0))
);
CREATE INDEX ix_jel_entry ON journal_entry_lines(journal_entry_id);
CREATE INDEX ix_jel_account ON journal_entry_lines(account_id);

-- ---------- PAYMENTS ----------
CREATE TABLE payments (
    id                 UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    payment_number     VARCHAR(30) NOT NULL UNIQUE,
    booking_id         UUID NOT NULL REFERENCES bookings(id),
    customer_id        UUID NOT NULL REFERENCES customers(id),
    transaction_id     UUID UNIQUE REFERENCES transactions(id),
    amount             NUMERIC(19,2) NOT NULL CHECK (amount > 0),
    refunded_amount    NUMERIC(19,2) NOT NULL DEFAULT 0 CHECK (refunded_amount >= 0),
    payment_method     VARCHAR(20) NOT NULL CHECK (payment_method IN ('CASH','UPI','BANK_TRANSFER','CHEQUE','CARD','GATEWAY')),
    gateway            VARCHAR(30),
    gateway_order_id   VARCHAR(100),
    gateway_reference  VARCHAR(100),
    idempotency_key    VARCHAR(100) NOT NULL UNIQUE,
    payment_status     VARCHAR(20) NOT NULL DEFAULT 'CREATED'
                       CHECK (payment_status IN ('CREATED','SUCCESS','FAILED','PARTIALLY_REFUNDED','REFUNDED')),
    payment_date       TIMESTAMPTZ,
    received_by        UUID REFERENCES users(id),
    failure_reason     VARCHAR(255),
    version            BIGINT NOT NULL DEFAULT 0,
    created_at         TIMESTAMPTZ NOT NULL DEFAULT now(),
    updated_at         TIMESTAMPTZ NOT NULL DEFAULT now(),
    CHECK (refunded_amount <= amount),
    CHECK (payment_status NOT IN ('SUCCESS','PARTIALLY_REFUNDED','REFUNDED') OR transaction_id IS NOT NULL)
);
CREATE UNIQUE INDEX ux_payments_gateway_ref ON payments(gateway, gateway_reference) WHERE gateway_reference IS NOT NULL;
CREATE UNIQUE INDEX ux_payments_gateway_order ON payments(gateway, gateway_order_id) WHERE gateway_order_id IS NOT NULL;
CREATE INDEX ix_payments_booking ON payments(booking_id);

-- ---------- EXPENSES ----------
CREATE TABLE expenses (
    id                     UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    expense_number         VARCHAR(30) NOT NULL UNIQUE,
    business_id            UUID REFERENCES businesses(id),
    expense_category       VARCHAR(30) NOT NULL CHECK (expense_category IN (
                             'ASSET_PURCHASE','MAINTENANCE','FUEL','RENT','UTILITIES','SUPPLIES','TRANSPORT',
                             'PROFESSIONAL_FEES','INSURANCE','MARKETING','TAXES_AND_FEES','OTHER')),
    description            TEXT NOT NULL,
    vendor_name            VARCHAR(150),
    amount                 NUMERIC(19,2) NOT NULL CHECK (amount > 0),
    approved_amount        NUMERIC(19,2) CHECK (approved_amount IS NULL OR approved_amount > 0),
    quotation_document_id  UUID REFERENCES documents(id),
    receipt_document_id    UUID REFERENCES documents(id),
    asset_id               UUID REFERENCES assets(id),
    approval_mode          VARCHAR(20) NOT NULL CHECK (approval_mode IN ('DELEGATED','SHAREHOLDER_VOTE')),
    approval_id            UUID REFERENCES approvals(id),
    created_by             UUID NOT NULL REFERENCES users(id),
    expense_date           DATE NOT NULL,
    status                 VARCHAR(20) NOT NULL DEFAULT 'PENDING_APPROVAL'
                           CHECK (status IN ('PENDING_APPROVAL','APPROVED','REJECTED','PAID','CANCELLED')),
    rejection_reason       TEXT,
    transaction_id         UUID UNIQUE REFERENCES transactions(id),
    version                BIGINT NOT NULL DEFAULT 0,
    created_at             TIMESTAMPTZ NOT NULL DEFAULT now(),
    updated_at             TIMESTAMPTZ NOT NULL DEFAULT now(),
    CHECK (status <> 'PAID' OR transaction_id IS NOT NULL),
    CHECK (approved_amount IS NULL OR approved_amount <= amount)
);
CREATE INDEX ix_expenses_status ON expenses(status, created_at DESC);

ALTER TABLE asset_maintenance ADD CONSTRAINT fk_maintenance_expense FOREIGN KEY (expense_id) REFERENCES expenses(id);

CREATE TABLE expense_approvals (
    id               UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    expense_id       UUID NOT NULL REFERENCES expenses(id),
    approval_id      UUID REFERENCES approvals(id),
    approver_user_id UUID REFERENCES users(id),
    decision         VARCHAR(10) NOT NULL CHECK (decision IN ('APPROVED','REJECTED')),
    approved_amount  NUMERIC(19,2),
    reason           TEXT,
    status           VARCHAR(20) NOT NULL DEFAULT 'FINAL' CHECK (status IN ('FINAL')),
    created_at       TIMESTAMPTZ NOT NULL DEFAULT now(),
    CONSTRAINT uq_expense_decision UNIQUE (expense_id)
);

-- ---------- RECONCILIATION ----------
CREATE TABLE payment_reconciliation (
    id                     UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    account_id             UUID NOT NULL REFERENCES financial_accounts(id),
    transaction_id         UUID REFERENCES transactions(id),
    gateway_reference      VARCHAR(100),
    bank_reference         VARCHAR(100),
    statement_date         DATE NOT NULL,
    expected_amount        NUMERIC(19,2) NOT NULL,
    actual_amount          NUMERIC(19,2) NOT NULL,
    reconciliation_date    TIMESTAMPTZ NOT NULL DEFAULT now(),
    reconciliation_status  VARCHAR(20) NOT NULL CHECK (reconciliation_status IN ('MATCHED','MISMATCH','UNMATCHED')),
    remarks                TEXT,
    reconciled_by          UUID NOT NULL REFERENCES users(id)
);
CREATE UNIQUE INDEX ux_recon_transaction ON payment_reconciliation(transaction_id) WHERE transaction_id IS NOT NULL;

CREATE TABLE payment_reconciliation_items (
    id                 UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    reconciliation_id  UUID NOT NULL REFERENCES payment_reconciliation(id) ON DELETE CASCADE,
    payment_id         UUID REFERENCES payments(id),
    amount             NUMERIC(19,2) NOT NULL,
    note               VARCHAR(255)
);

-- ---------- REFUNDS ----------
CREATE TABLE refunds (
    id                UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    refund_number     VARCHAR(30) NOT NULL UNIQUE,
    payment_id        UUID NOT NULL REFERENCES payments(id),
    booking_id        UUID NOT NULL REFERENCES bookings(id),
    customer_id       UUID NOT NULL REFERENCES customers(id),
    refund_amount     NUMERIC(19,2) NOT NULL CHECK (refund_amount > 0),
    refund_reason     TEXT NOT NULL,
    refund_reference  VARCHAR(100),
    approval_id       UUID REFERENCES approvals(id),
    approved_by       UUID REFERENCES users(id),
    approved_at       TIMESTAMPTZ,
    rejection_reason  TEXT,
    refund_status     VARCHAR(20) NOT NULL DEFAULT 'REQUESTED' CHECK (refund_status IN ('REQUESTED','APPROVED','REJECTED','PROCESSED','FAILED')),
    refund_date       TIMESTAMPTZ,
    transaction_id    UUID UNIQUE REFERENCES transactions(id),
    requested_by      UUID NOT NULL REFERENCES users(id),
    version           BIGINT NOT NULL DEFAULT 0,
    created_at        TIMESTAMPTZ NOT NULL DEFAULT now(),
    updated_at        TIMESTAMPTZ NOT NULL DEFAULT now(),
    CHECK (refund_status <> 'PROCESSED' OR transaction_id IS NOT NULL)
);
CREATE UNIQUE INDEX ux_refund_open_per_payment ON refunds(payment_id) WHERE refund_status IN ('REQUESTED','APPROVED');

-- ---------- COMPLAINTS ----------
CREATE TABLE complaints (
    id                 UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    complaint_number   VARCHAR(30) NOT NULL UNIQUE,
    raised_by          UUID NOT NULL REFERENCES users(id),
    complainant_type   VARCHAR(10) NOT NULL CHECK (complainant_type IN ('CUSTOMER','WORKER')),
    customer_id        UUID REFERENCES customers(id),
    worker_id          UUID REFERENCES workers(id),
    booking_id         UUID REFERENCES bookings(id),
    complaint_type     VARCHAR(30) NOT NULL CHECK (complaint_type IN (
                         'BOOKING','SERVICE_QUALITY','PAYMENT','WORKER','REFUND',
                         'SALARY_DISPUTE','ATTENDANCE_DISPUTE','WORK_ASSIGNMENT','ADMINISTRATIVE','OTHER')),
    subject            VARCHAR(200) NOT NULL,
    description        TEXT NOT NULL,
    priority           VARCHAR(10) NOT NULL DEFAULT 'MEDIUM' CHECK (priority IN ('LOW','MEDIUM','HIGH')),
    assigned_to        UUID REFERENCES users(id),
    resolution         TEXT,
    status             VARCHAR(20) NOT NULL DEFAULT 'OPEN' CHECK (status IN ('OPEN','ASSIGNED','IN_PROGRESS','RESOLVED','REJECTED','CLOSED')),
    version            BIGINT NOT NULL DEFAULT 0,
    created_at         TIMESTAMPTZ NOT NULL DEFAULT now(),
    updated_at         TIMESTAMPTZ NOT NULL DEFAULT now(),
    resolved_at        TIMESTAMPTZ
);
CREATE INDEX ix_complaints_status ON complaints(status, created_at DESC);

CREATE TABLE complaint_history (
    id            UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    complaint_id  UUID NOT NULL REFERENCES complaints(id),
    action        VARCHAR(40) NOT NULL,
    from_status   VARCHAR(20),
    to_status     VARCHAR(20),
    note          TEXT,
    actor_user_id UUID NOT NULL REFERENCES users(id),
    created_at    TIMESTAMPTZ NOT NULL DEFAULT now()
);

-- ---------- CLOSING & PROFIT DISTRIBUTION ----------
CREATE TABLE financial_closing_records (
    id                    UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    financial_period_id   UUID NOT NULL UNIQUE REFERENCES financial_periods(id),
    run_key               VARCHAR(7) NOT NULL UNIQUE,      -- YYYY-MM, guarantees idempotency
    status                VARCHAR(20) NOT NULL CHECK (status IN ('RUNNING','COMPLETED','FAILED')),
    triggered_by          VARCHAR(20) NOT NULL CHECK (triggered_by IN ('SCHEDULER','MANUAL')),
    triggered_by_user     UUID REFERENCES users(id),
    depreciation_entry_id UUID REFERENCES journal_entries(id),
    report_json           JSONB,
    report_document_id    UUID REFERENCES documents(id),
    error_message         TEXT,
    started_at            TIMESTAMPTZ NOT NULL DEFAULT now(),
    completed_at          TIMESTAMPTZ
);

CREATE TABLE distribution_batches (
    id                           UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    financial_period_id          UUID NOT NULL REFERENCES financial_periods(id),
    record_date                  DATE NOT NULL,
    total_distributable          NUMERIC(19,2) NOT NULL CHECK (total_distributable >= 0),
    total_proposed               NUMERIC(19,2) NOT NULL CHECK (total_proposed > 0),
    tds_rate                     NUMERIC(5,2) NOT NULL DEFAULT 0 CHECK (tds_rate >= 0 AND tds_rate <= 100),
    status                       VARCHAR(30) NOT NULL DEFAULT 'PROPOSED'
                                 CHECK (status IN ('PROPOSED','ACCOUNTING_VERIFIED','PENDING_APPROVAL','APPROVED','DECLARED','PAID','REJECTED','CANCELLED')),
    accounting_verified_by       UUID REFERENCES users(id),
    accounting_verified_at       TIMESTAMPTZ,
    legal_check_confirmed        BOOLEAN NOT NULL DEFAULT FALSE,
    legal_check_notes            TEXT,
    board_resolution_document_id UUID REFERENCES documents(id),
    approval_id                  UUID REFERENCES approvals(id),
    declaration_entry_id         UUID REFERENCES journal_entries(id),
    proposed_by                  UUID NOT NULL REFERENCES users(id),
    version                      BIGINT NOT NULL DEFAULT 0,
    created_at                   TIMESTAMPTZ NOT NULL DEFAULT now(),
    CHECK (total_proposed <= total_distributable),
    CHECK (accounting_verified_by IS NULL OR accounting_verified_by <> proposed_by)
);
CREATE UNIQUE INDEX ux_distribution_active ON distribution_batches(financial_period_id)
    WHERE status NOT IN ('REJECTED','CANCELLED');

CREATE TABLE profit_distributions (
    id                    UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    batch_id              UUID NOT NULL REFERENCES distribution_batches(id),
    financial_period_id   UUID NOT NULL REFERENCES financial_periods(id),
    shareholder_id        UUID NOT NULL REFERENCES shareholders(id),
    share_class_id        UUID NOT NULL REFERENCES share_classes(id),
    shares_held           BIGINT NOT NULL CHECK (shares_held > 0),
    share_percentage      NUMERIC(9,6) NOT NULL CHECK (share_percentage > 0 AND share_percentage <= 100),
    proposed_amount       NUMERIC(19,2) NOT NULL CHECK (proposed_amount >= 0),
    approved_amount       NUMERIC(19,2),
    tds_amount            NUMERIC(19,2) NOT NULL DEFAULT 0 CHECK (tds_amount >= 0),
    net_amount            NUMERIC(19,2),
    approval_id           UUID REFERENCES approvals(id),
    payment_status        VARCHAR(20) NOT NULL DEFAULT 'PROPOSED'
                          CHECK (payment_status IN ('PROPOSED','APPROVED','PAID','REJECTED','CANCELLED')),
    payment_date          TIMESTAMPTZ,
    transaction_reference VARCHAR(100),
    transaction_id        UUID UNIQUE REFERENCES transactions(id),
    version               BIGINT NOT NULL DEFAULT 0,
    created_at            TIMESTAMPTZ NOT NULL DEFAULT now(),
    CONSTRAINT uq_distribution_holder UNIQUE (batch_id, shareholder_id, share_class_id),
    CHECK (payment_status <> 'PAID' OR transaction_id IS NOT NULL)
);

-- ---------- BLOCKCHAIN (outbox + confirmed records). Hashes and minimal metadata only. ----------
CREATE TABLE blockchain_outbox (
    id              UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    event_type      VARCHAR(40) NOT NULL,
    aggregate_type  VARCHAR(40) NOT NULL,
    aggregate_id    UUID NOT NULL,
    payload         JSONB NOT NULL,
    payload_hash    CHAR(64) NOT NULL,
    previous_hash   CHAR(64),
    chain_hash      CHAR(64) NOT NULL UNIQUE,
    sequence_no     BIGINT NOT NULL UNIQUE,
    status          VARCHAR(20) NOT NULL DEFAULT 'PENDING' CHECK (status IN ('PENDING','SUBMITTED','CONFIRMED','FAILED')),
    attempts        INT NOT NULL DEFAULT 0,
    last_error      TEXT,
    next_attempt_at TIMESTAMPTZ NOT NULL DEFAULT now(),
    created_at      TIMESTAMPTZ NOT NULL DEFAULT now(),
    processed_at    TIMESTAMPTZ
);
CREATE INDEX ix_outbox_pending ON blockchain_outbox(status, next_attempt_at) WHERE status IN ('PENDING','FAILED','SUBMITTED');

CREATE TABLE blockchain_records (
    id                  UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    outbox_id           UUID NOT NULL UNIQUE REFERENCES blockchain_outbox(id),
    event_type          VARCHAR(40) NOT NULL,
    transaction_id      UUID REFERENCES transactions(id),
    approval_id         UUID REFERENCES approvals(id),
    reference_type      VARCHAR(40) NOT NULL,
    reference_id        UUID NOT NULL,
    blockchain_network  VARCHAR(60) NOT NULL,
    channel_name        VARCHAR(60) NOT NULL,
    chaincode_name      VARCHAR(60) NOT NULL,
    transaction_hash    CHAR(64) NOT NULL UNIQUE,
    previous_hash       CHAR(64),
    fabric_tx_id        VARCHAR(100) NOT NULL UNIQUE,
    block_number        BIGINT,
    recorded_at         TIMESTAMPTZ NOT NULL,
    confirmed_at        TIMESTAMPTZ NOT NULL,
    verification_status VARCHAR(20) NOT NULL DEFAULT 'CONFIRMED' CHECK (verification_status IN ('CONFIRMED','VERIFIED','MISMATCH')),
    last_verified_at    TIMESTAMPTZ
);
CREATE INDEX ix_blockchain_records_ref ON blockchain_records(reference_type, reference_id);

CREATE SEQUENCE blockchain_outbox_seq START 1;
CREATE SEQUENCE document_number_seq START 1000;
