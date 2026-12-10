-- =====================================================================
-- V3: Customers, services, assets, bookings, availability, workers, salary
-- =====================================================================

CREATE TABLE customers (
    id             UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    user_id        UUID UNIQUE REFERENCES users(id),
    customer_code  VARCHAR(20) NOT NULL UNIQUE,
    full_name      VARCHAR(150) NOT NULL,
    phone          VARCHAR(20),
    email          VARCHAR(255),
    address        TEXT,
    village        VARCHAR(100),
    created_by     UUID REFERENCES users(id),
    version        BIGINT NOT NULL DEFAULT 0,
    created_at     TIMESTAMPTZ NOT NULL DEFAULT now(),
    updated_at     TIMESTAMPTZ NOT NULL DEFAULT now()
);

CREATE TABLE services (
    id                  UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    business_id         UUID NOT NULL REFERENCES businesses(id),
    service_name        VARCHAR(150) NOT NULL,
    description         TEXT,
    pricing_type        VARCHAR(20) NOT NULL CHECK (pricing_type IN ('HOURLY','HALF_DAY','FULL_DAY','PER_TRIP','PER_EVENT','PER_QUANTITY','CUSTOM')),
    hourly_rate         NUMERIC(19,2) CHECK (hourly_rate IS NULL OR hourly_rate >= 0),
    half_day_rate       NUMERIC(19,2) CHECK (half_day_rate IS NULL OR half_day_rate >= 0),
    full_day_rate       NUMERIC(19,2) CHECK (full_day_rate IS NULL OR full_day_rate >= 0),
    trip_rate           NUMERIC(19,2) CHECK (trip_rate IS NULL OR trip_rate >= 0),
    event_rate          NUMERIC(19,2) CHECK (event_rate IS NULL OR event_rate >= 0),
    unit_rate           NUMERIC(19,2) CHECK (unit_rate IS NULL OR unit_rate >= 0),
    custom_pricing_note TEXT,
    min_quantity        INT NOT NULL DEFAULT 1 CHECK (min_quantity >= 1),
    unit_label          VARCHAR(30) NOT NULL DEFAULT 'unit',
    status              VARCHAR(20) NOT NULL DEFAULT 'ACTIVE' CHECK (status IN ('ACTIVE','INACTIVE')),
    version             BIGINT NOT NULL DEFAULT 0,
    created_at          TIMESTAMPTZ NOT NULL DEFAULT now(),
    updated_at          TIMESTAMPTZ NOT NULL DEFAULT now(),
    CONSTRAINT uq_service_name UNIQUE (business_id, service_name),
    CHECK (
        (pricing_type = 'HOURLY'       AND hourly_rate   IS NOT NULL) OR
        (pricing_type = 'HALF_DAY'     AND half_day_rate IS NOT NULL) OR
        (pricing_type = 'FULL_DAY'     AND full_day_rate IS NOT NULL) OR
        (pricing_type = 'PER_TRIP'     AND trip_rate     IS NOT NULL) OR
        (pricing_type = 'PER_EVENT'    AND event_rate    IS NOT NULL) OR
        (pricing_type = 'PER_QUANTITY' AND unit_rate     IS NOT NULL) OR
        (pricing_type = 'CUSTOM')
    )
);
CREATE INDEX ix_services_business ON services(business_id) WHERE status = 'ACTIVE';

CREATE TABLE assets (
    id                     UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    business_id            UUID REFERENCES businesses(id),
    asset_code             VARCHAR(30) NOT NULL UNIQUE,
    asset_name             VARCHAR(150) NOT NULL,
    asset_category         VARCHAR(60) NOT NULL,
    total_quantity         INT NOT NULL DEFAULT 1 CHECK (total_quantity >= 1),
    registration_number    VARCHAR(30),
    purchase_date          DATE,
    purchase_price         NUMERIC(19,2) CHECK (purchase_price IS NULL OR purchase_price >= 0),
    ownership_type         VARCHAR(20) NOT NULL DEFAULT 'COMPANY_OWNED' CHECK (ownership_type IN ('COMPANY_OWNED','LEASED','HIRE_PURCHASE','MEMBER_LOANED')),
    legal_owner            VARCHAR(200),
    current_condition      VARCHAR(20) NOT NULL DEFAULT 'GOOD' CHECK (current_condition IN ('NEW','GOOD','FAIR','POOR','DAMAGED')),
    insurance_policy_number VARCHAR(60),
    insurance_expiry       DATE,
    useful_life_months     INT CHECK (useful_life_months IS NULL OR useful_life_months > 0),
    salvage_value          NUMERIC(19,2) NOT NULL DEFAULT 0 CHECK (salvage_value >= 0),
    next_maintenance_date  DATE,
    resale_value           NUMERIC(19,2),
    resale_date            DATE,
    purchase_approval_id   UUID REFERENCES approvals(id),
    status                 VARCHAR(20) NOT NULL DEFAULT 'AVAILABLE' CHECK (status IN ('AVAILABLE','MAINTENANCE','RETIRED','SOLD')),
    version                BIGINT NOT NULL DEFAULT 0,
    created_at             TIMESTAMPTZ NOT NULL DEFAULT now(),
    updated_at             TIMESTAMPTZ NOT NULL DEFAULT now()
);
CREATE UNIQUE INDEX ux_assets_registration ON assets(registration_number) WHERE registration_number IS NOT NULL;

CREATE TABLE service_assets (
    id                UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    service_id        UUID NOT NULL REFERENCES services(id) ON DELETE CASCADE,
    asset_id          UUID NOT NULL REFERENCES assets(id),
    quantity_required INT NOT NULL DEFAULT 1 CHECK (quantity_required >= 1),
    CONSTRAINT uq_service_asset UNIQUE (service_id, asset_id)
);

CREATE TABLE asset_maintenance (
    id                    UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    asset_id              UUID NOT NULL REFERENCES assets(id),
    maintenance_type      VARCHAR(30) NOT NULL CHECK (maintenance_type IN ('ROUTINE','REPAIR','INSPECTION','SERVICE','OTHER')),
    description           TEXT,
    maintenance_date      DATE NOT NULL,
    cost                  NUMERIC(19,2) NOT NULL DEFAULT 0 CHECK (cost >= 0),
    service_provider      VARCHAR(150),
    next_maintenance_date DATE,
    expense_id            UUID,   -- FK added in V4
    status                VARCHAR(20) NOT NULL DEFAULT 'SCHEDULED' CHECK (status IN ('SCHEDULED','IN_PROGRESS','COMPLETED','CANCELLED')),
    created_by            UUID REFERENCES users(id),
    created_at            TIMESTAMPTZ NOT NULL DEFAULT now()
);
CREATE INDEX ix_asset_maintenance_asset ON asset_maintenance(asset_id, maintenance_date DESC);

CREATE TABLE asset_documents (
    id               UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    asset_id         UUID NOT NULL REFERENCES assets(id),
    document_id      UUID NOT NULL REFERENCES documents(id),
    document_type    VARCHAR(50) NOT NULL,
    document_number  VARCHAR(60),
    issue_date       DATE,
    expiry_date      DATE,
    uploaded_at      TIMESTAMPTZ NOT NULL DEFAULT now()
);
CREATE INDEX ix_asset_documents_expiry ON asset_documents(expiry_date);

CREATE TABLE bookings (
    id                  UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    booking_number      VARCHAR(30) NOT NULL UNIQUE,
    customer_id         UUID NOT NULL REFERENCES customers(id),
    business_id         UUID NOT NULL REFERENCES businesses(id),
    booking_date        TIMESTAMPTZ NOT NULL DEFAULT now(),
    service_start       TIMESTAMPTZ NOT NULL,
    service_end         TIMESTAMPTZ NOT NULL,
    total_amount        NUMERIC(19,2) NOT NULL CHECK (total_amount >= 0),
    amount_paid         NUMERIC(19,2) NOT NULL DEFAULT 0 CHECK (amount_paid >= 0),
    amount_refunded     NUMERIC(19,2) NOT NULL DEFAULT 0 CHECK (amount_refunded >= 0),
    booking_status      VARCHAR(20) NOT NULL DEFAULT 'PENDING'
                        CHECK (booking_status IN ('QUOTE_REQUESTED','PENDING','CONFIRMED','IN_PROGRESS','COMPLETED','CANCELLED','REJECTED')),
    payment_status      VARCHAR(20) NOT NULL DEFAULT 'UNPAID'
                        CHECK (payment_status IN ('UNPAID','PARTIALLY_PAID','PAID','PARTIALLY_REFUNDED','REFUNDED')),
    notes               TEXT,
    event_location      TEXT,
    cancellation_reason TEXT,
    created_by          UUID REFERENCES users(id),
    version             BIGINT NOT NULL DEFAULT 0,
    created_at          TIMESTAMPTZ NOT NULL DEFAULT now(),
    updated_at          TIMESTAMPTZ NOT NULL DEFAULT now(),
    CHECK (service_end > service_start),
    CHECK (amount_refunded <= amount_paid)
);
CREATE INDEX ix_bookings_customer ON bookings(customer_id, created_at DESC);
CREATE INDEX ix_bookings_business_dates ON bookings(business_id, service_start);

CREATE TABLE booking_items (
    id             UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    booking_id     UUID NOT NULL REFERENCES bookings(id) ON DELETE CASCADE,
    service_id     UUID NOT NULL REFERENCES services(id),
    pricing_type   VARCHAR(20) NOT NULL,
    quantity       INT NOT NULL CHECK (quantity >= 1),
    billable_units NUMERIC(12,2) NOT NULL CHECK (billable_units > 0),
    unit_price     NUMERIC(19,2) NOT NULL CHECK (unit_price >= 0),
    subtotal       NUMERIC(19,2) NOT NULL CHECK (subtotal >= 0)
);

-- Reservation ledger per asset. Status BLOCKED marks unavailability (maintenance / holiday).
CREATE TABLE availability (
    id                UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    asset_id          UUID NOT NULL REFERENCES assets(id),
    booking_id        UUID REFERENCES bookings(id),
    booking_item_id   UUID REFERENCES booking_items(id),
    start_time        TIMESTAMPTZ NOT NULL,
    end_time          TIMESTAMPTZ NOT NULL,
    quantity_reserved INT NOT NULL CHECK (quantity_reserved >= 1),
    status            VARCHAR(20) NOT NULL DEFAULT 'RESERVED' CHECK (status IN ('RESERVED','RELEASED','BLOCKED')),
    reason            VARCHAR(255),
    created_at        TIMESTAMPTZ NOT NULL DEFAULT now(),
    CHECK (end_time > start_time),
    CHECK (status = 'BLOCKED' OR booking_id IS NOT NULL)
);
CREATE INDEX ix_availability_asset_time ON availability(asset_id, start_time, end_time) WHERE status IN ('RESERVED','BLOCKED');

-- ---------- WORKERS ----------
CREATE TABLE workers (
    id                       UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    user_id                  UUID NOT NULL UNIQUE REFERENCES users(id),
    employee_code            VARCHAR(20) NOT NULL UNIQUE,
    business_id              UUID REFERENCES businesses(id),
    designation              VARCHAR(100),
    joining_date             DATE NOT NULL,
    employment_type          VARCHAR(20) NOT NULL CHECK (employment_type IN ('FULL_TIME','PART_TIME','CONTRACT','DAILY_WAGE')),
    salary_type              VARCHAR(20) NOT NULL CHECK (salary_type IN ('HOURLY','DAILY','MONTHLY','PER_TRIP','PER_EVENT','COMMISSION')),
    base_rate                NUMERIC(19,2) NOT NULL CHECK (base_rate >= 0),
    commission_percent       NUMERIC(5,2) CHECK (commission_percent IS NULL OR (commission_percent >= 0 AND commission_percent <= 100)),
    overtime_multiplier      NUMERIC(4,2) NOT NULL DEFAULT 1.50 CHECK (overtime_multiplier >= 1),
    standard_daily_hours     NUMERIC(4,2) NOT NULL DEFAULT 8 CHECK (standard_daily_hours > 0 AND standard_daily_hours <= 24),
    bank_account_encrypted   VARCHAR(255),
    status                   VARCHAR(20) NOT NULL DEFAULT 'ACTIVE' CHECK (status IN ('ACTIVE','INACTIVE','TERMINATED')),
    version                  BIGINT NOT NULL DEFAULT 0,
    created_at               TIMESTAMPTZ NOT NULL DEFAULT now(),
    updated_at               TIMESTAMPTZ NOT NULL DEFAULT now(),
    CHECK (salary_type <> 'COMMISSION' OR commission_percent IS NOT NULL)
);

CREATE TABLE booking_assignments (
    id                UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    booking_id        UUID NOT NULL REFERENCES bookings(id),
    worker_id         UUID NOT NULL REFERENCES workers(id),
    assigned_by       UUID NOT NULL REFERENCES users(id),
    assigned_at       TIMESTAMPTZ NOT NULL DEFAULT now(),
    assignment_status VARCHAR(20) NOT NULL DEFAULT 'ASSIGNED' CHECK (assignment_status IN ('ASSIGNED','COMPLETED','CANCELLED')),
    CONSTRAINT uq_booking_worker UNIQUE (booking_id, worker_id)
);

CREATE TABLE worker_attendance (
    id                UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    worker_id         UUID NOT NULL REFERENCES workers(id),
    attendance_date   DATE NOT NULL,
    check_in          TIMESTAMPTZ,
    check_out         TIMESTAMPTZ,
    hours_worked      NUMERIC(5,2) CHECK (hours_worked IS NULL OR (hours_worked >= 0 AND hours_worked <= 24)),
    overtime_hours    NUMERIC(5,2) NOT NULL DEFAULT 0 CHECK (overtime_hours >= 0),
    attendance_status VARCHAR(20) NOT NULL DEFAULT 'PRESENT' CHECK (attendance_status IN ('PRESENT','ABSENT','HALF_DAY','LEAVE','HOLIDAY')),
    verified_by       UUID REFERENCES users(id),
    verified_at       TIMESTAMPTZ,
    notes             TEXT,
    created_at        TIMESTAMPTZ NOT NULL DEFAULT now(),
    CONSTRAINT uq_attendance_day UNIQUE (worker_id, attendance_date),
    CHECK (check_out IS NULL OR check_in IS NULL OR check_out > check_in)
);

CREATE TABLE work_assignments (
    id                    UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    worker_id             UUID NOT NULL REFERENCES workers(id),
    business_id           UUID NOT NULL REFERENCES businesses(id),
    booking_id            UUID REFERENCES bookings(id),
    booking_assignment_id UUID UNIQUE REFERENCES booking_assignments(id),
    work_description      TEXT NOT NULL,
    work_date             DATE NOT NULL,
    scheduled_start       TIMESTAMPTZ,
    scheduled_end         TIMESTAMPTZ,
    hours_worked          NUMERIC(6,2) CHECK (hours_worked IS NULL OR hours_worked >= 0),
    trips_completed       INT CHECK (trips_completed IS NULL OR trips_completed >= 0),
    events_completed      INT CHECK (events_completed IS NULL OR events_completed >= 0),
    revenue_generated     NUMERIC(19,2) CHECK (revenue_generated IS NULL OR revenue_generated >= 0),
    work_status           VARCHAR(20) NOT NULL DEFAULT 'ASSIGNED' CHECK (work_status IN ('ASSIGNED','IN_PROGRESS','SUBMITTED','VERIFIED','REJECTED','CANCELLED')),
    completion_notes      TEXT,
    proof_document_id     UUID REFERENCES documents(id),
    submitted_at          TIMESTAMPTZ,
    verified_by           UUID REFERENCES users(id),
    verified_at           TIMESTAMPTZ,
    rejection_reason      TEXT,
    assigned_by           UUID NOT NULL REFERENCES users(id),
    version               BIGINT NOT NULL DEFAULT 0,
    created_at            TIMESTAMPTZ NOT NULL DEFAULT now()
);
CREATE INDEX ix_work_assignments_worker ON work_assignments(worker_id, work_date DESC);

CREATE TABLE employee_leaves (
    id           UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    worker_id    UUID NOT NULL REFERENCES workers(id),
    leave_type   VARCHAR(20) NOT NULL CHECK (leave_type IN ('CASUAL','SICK','EARNED','UNPAID','OTHER')),
    start_date   DATE NOT NULL,
    end_date     DATE NOT NULL,
    reason       TEXT,
    status       VARCHAR(20) NOT NULL DEFAULT 'PENDING' CHECK (status IN ('PENDING','APPROVED','REJECTED','CANCELLED')),
    decided_by   UUID REFERENCES users(id),
    decided_at   TIMESTAMPTZ,
    created_at   TIMESTAMPTZ NOT NULL DEFAULT now(),
    CHECK (end_date >= start_date)
);

CREATE TABLE salary_records (
    id                 UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    worker_id          UUID NOT NULL REFERENCES workers(id),
    work_assignment_id UUID REFERENCES work_assignments(id),
    period_start       DATE NOT NULL,
    period_end         DATE NOT NULL,
    salary_type        VARCHAR(20) NOT NULL,
    units              NUMERIC(12,2) NOT NULL DEFAULT 0,
    basic_amount       NUMERIC(19,2) NOT NULL CHECK (basic_amount >= 0),
    overtime_amount    NUMERIC(19,2) NOT NULL DEFAULT 0 CHECK (overtime_amount >= 0),
    bonus              NUMERIC(19,2) NOT NULL DEFAULT 0 CHECK (bonus >= 0),
    deduction          NUMERIC(19,2) NOT NULL DEFAULT 0 CHECK (deduction >= 0),
    total_salary       NUMERIC(19,2) NOT NULL CHECK (total_salary >= 0),
    payment_status     VARCHAR(20) NOT NULL DEFAULT 'DRAFT' CHECK (payment_status IN ('DRAFT','APPROVED','PAID','CANCELLED')),
    created_by         UUID NOT NULL REFERENCES users(id),
    approved_by        UUID REFERENCES users(id),
    approved_at        TIMESTAMPTZ,
    paid_at            TIMESTAMPTZ,
    payment_reference  VARCHAR(100),
    transaction_id     UUID,  -- FK added in V4
    salary_date        DATE,
    version            BIGINT NOT NULL DEFAULT 0,
    created_at         TIMESTAMPTZ NOT NULL DEFAULT now(),
    CHECK (period_end >= period_start),
    CHECK (total_salary = basic_amount + overtime_amount + bonus - deduction),
    CHECK (payment_status <> 'PAID' OR transaction_id IS NOT NULL)
);
-- one live salary record per worker per period (prevents duplicate salary payments)
CREATE UNIQUE INDEX ux_salary_period ON salary_records(worker_id, period_start, period_end) WHERE payment_status <> 'CANCELLED';

CREATE TABLE salary_components (
    id               UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    salary_record_id UUID NOT NULL REFERENCES salary_records(id) ON DELETE CASCADE,
    component_type   VARCHAR(20) NOT NULL CHECK (component_type IN ('EARNING','DEDUCTION')),
    name             VARCHAR(100) NOT NULL,
    amount           NUMERIC(19,2) NOT NULL CHECK (amount >= 0),
    created_at       TIMESTAMPTZ NOT NULL DEFAULT now()
);
