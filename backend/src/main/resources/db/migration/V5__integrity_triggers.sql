-- =====================================================================
-- V5: Database-level integrity guarantees (defence in depth: these hold
--     even if application code has a bug or someone uses psql directly)
-- =====================================================================

-- Generic: reject UPDATE / DELETE on append-only tables
CREATE OR REPLACE FUNCTION fbn_forbid_modification() RETURNS trigger AS $$
BEGIN
    RAISE EXCEPTION 'FBN_IMMUTABLE: % on % is not permitted (append-only record)', TG_OP, TG_TABLE_NAME
        USING ERRCODE = 'P0001';
END;
$$ LANGUAGE plpgsql;

CREATE TRIGGER trg_journal_entries_immutable BEFORE UPDATE OR DELETE ON journal_entries
    FOR EACH ROW EXECUTE FUNCTION fbn_forbid_modification();
CREATE TRIGGER trg_journal_lines_immutable BEFORE UPDATE OR DELETE ON journal_entry_lines
    FOR EACH ROW EXECUTE FUNCTION fbn_forbid_modification();
CREATE TRIGGER trg_votes_immutable BEFORE UPDATE OR DELETE ON votes
    FOR EACH ROW EXECUTE FUNCTION fbn_forbid_modification();
CREATE TRIGGER trg_audit_immutable BEFORE UPDATE OR DELETE ON audit_logs
    FOR EACH ROW EXECUTE FUNCTION fbn_forbid_modification();
CREATE TRIGGER trg_approval_history_immutable BEFORE UPDATE OR DELETE ON approval_history
    FOR EACH ROW EXECUTE FUNCTION fbn_forbid_modification();
CREATE TRIGGER trg_complaint_history_immutable BEFORE UPDATE OR DELETE ON complaint_history
    FOR EACH ROW EXECUTE FUNCTION fbn_forbid_modification();
CREATE TRIGGER trg_eligible_voters_immutable BEFORE UPDATE OR DELETE ON approval_eligible_voters
    FOR EACH ROW EXECUTE FUNCTION fbn_forbid_modification();
CREATE TRIGGER trg_expense_approvals_immutable BEFORE UPDATE OR DELETE ON expense_approvals
    FOR EACH ROW EXECUTE FUNCTION fbn_forbid_modification();

-- Financial transactions: immutable except one-time verification stamp
CREATE OR REPLACE FUNCTION fbn_transactions_guard() RETURNS trigger AS $$
BEGIN
    IF TG_OP = 'DELETE' THEN
        RAISE EXCEPTION 'FBN_IMMUTABLE: posted financial transactions cannot be deleted; create a reversal' USING ERRCODE = 'P0001';
    END IF;
    IF OLD.verified_by IS NOT NULL
       OR (to_jsonb(NEW) - 'verified_by' - 'verified_at') <> (to_jsonb(OLD) - 'verified_by' - 'verified_at') THEN
        RAISE EXCEPTION 'FBN_IMMUTABLE: posted financial transactions cannot be modified; create a reversal' USING ERRCODE = 'P0001';
    END IF;
    RETURN NEW;
END;
$$ LANGUAGE plpgsql;
CREATE TRIGGER trg_transactions_guard BEFORE UPDATE OR DELETE ON transactions
    FOR EACH ROW EXECUTE FUNCTION fbn_transactions_guard();

-- Recorded share register entries are final
CREATE OR REPLACE FUNCTION fbn_share_tx_guard() RETURNS trigger AS $$
BEGIN
    IF TG_OP = 'DELETE' THEN
        RAISE EXCEPTION 'FBN_IMMUTABLE: share register entries cannot be deleted' USING ERRCODE = 'P0001';
    END IF;
    IF OLD.status IN ('RECORDED','REJECTED','CANCELLED') THEN
        RAISE EXCEPTION 'FBN_IMMUTABLE: share transaction % is final (%)', OLD.id, OLD.status USING ERRCODE = 'P0001';
    END IF;
    IF NEW.shareholder_id <> OLD.shareholder_id OR NEW.number_of_shares <> OLD.number_of_shares
       OR NEW.share_class_id <> OLD.share_class_id OR NEW.transaction_type <> OLD.transaction_type THEN
        RAISE EXCEPTION 'FBN_IMMUTABLE: core share transaction fields cannot change' USING ERRCODE = 'P0001';
    END IF;
    RETURN NEW;
END;
$$ LANGUAGE plpgsql;
CREATE TRIGGER trg_share_tx_guard BEFORE UPDATE OR DELETE ON share_transactions
    FOR EACH ROW EXECUTE FUNCTION fbn_share_tx_guard();

-- Shareholding snapshots: only closing a CURRENT row (effective_to/status) is allowed
CREATE OR REPLACE FUNCTION fbn_shareholdings_guard() RETURNS trigger AS $$
BEGIN
    IF TG_OP = 'DELETE' THEN
        RAISE EXCEPTION 'FBN_IMMUTABLE: shareholding history cannot be deleted' USING ERRCODE = 'P0001';
    END IF;
    IF OLD.status <> 'CURRENT' OR NEW.status <> 'HISTORICAL'
       OR NEW.number_of_shares <> OLD.number_of_shares OR NEW.effective_from <> OLD.effective_from
       OR NEW.shareholder_id <> OLD.shareholder_id OR NEW.share_class_id <> OLD.share_class_id THEN
        RAISE EXCEPTION 'FBN_IMMUTABLE: ownership cannot be edited directly; record a share transaction' USING ERRCODE = 'P0001';
    END IF;
    RETURN NEW;
END;
$$ LANGUAGE plpgsql;
CREATE TRIGGER trg_shareholdings_guard BEFORE UPDATE OR DELETE ON shareholdings
    FOR EACH ROW EXECUTE FUNCTION fbn_shareholdings_guard();

-- Finalised approvals cannot be re-opened or altered
CREATE OR REPLACE FUNCTION fbn_approvals_guard() RETURNS trigger AS $$
BEGIN
    IF TG_OP = 'DELETE' THEN
        RAISE EXCEPTION 'FBN_IMMUTABLE: approvals cannot be deleted' USING ERRCODE = 'P0001';
    END IF;
    IF OLD.status <> 'PENDING' THEN
        RAISE EXCEPTION 'FBN_IMMUTABLE: approval % is already %', OLD.id, OLD.status USING ERRCODE = 'P0001';
    END IF;
    IF NEW.required_percentage <> OLD.required_percentage OR NEW.record_date <> OLD.record_date
       OR NEW.reference_id <> OLD.reference_id OR NEW.approval_type <> OLD.approval_type THEN
        RAISE EXCEPTION 'FBN_IMMUTABLE: approval rules are fixed once voting opens' USING ERRCODE = 'P0001';
    END IF;
    RETURN NEW;
END;
$$ LANGUAGE plpgsql;
CREATE TRIGGER trg_approvals_guard BEFORE UPDATE OR DELETE ON approvals
    FOR EACH ROW EXECUTE FUNCTION fbn_approvals_guard();

-- Blockchain records: only verification fields may change
CREATE OR REPLACE FUNCTION fbn_blockchain_records_guard() RETURNS trigger AS $$
BEGIN
    IF TG_OP = 'DELETE' OR (to_jsonb(NEW) - 'verification_status' - 'last_verified_at')
                           <> (to_jsonb(OLD) - 'verification_status' - 'last_verified_at') THEN
        RAISE EXCEPTION 'FBN_IMMUTABLE: blockchain records cannot be modified' USING ERRCODE = 'P0001';
    END IF;
    RETURN NEW;
END;
$$ LANGUAGE plpgsql;
CREATE TRIGGER trg_blockchain_records_guard BEFORE UPDATE OR DELETE ON blockchain_records
    FOR EACH ROW EXECUTE FUNCTION fbn_blockchain_records_guard();

-- Outbox hash chain fields are fixed once written
CREATE OR REPLACE FUNCTION fbn_outbox_guard() RETURNS trigger AS $$
BEGIN
    IF TG_OP = 'DELETE' OR NEW.payload <> OLD.payload OR NEW.payload_hash <> OLD.payload_hash
       OR NEW.chain_hash <> OLD.chain_hash OR NEW.previous_hash IS DISTINCT FROM OLD.previous_hash
       OR NEW.sequence_no <> OLD.sequence_no THEN
        RAISE EXCEPTION 'FBN_IMMUTABLE: blockchain outbox payloads are immutable' USING ERRCODE = 'P0001';
    END IF;
    RETURN NEW;
END;
$$ LANGUAGE plpgsql;
CREATE TRIGGER trg_outbox_guard BEFORE UPDATE OR DELETE ON blockchain_outbox
    FOR EACH ROW EXECUTE FUNCTION fbn_outbox_guard();

-- Double entry: every journal entry must balance and match its header totals at COMMIT time.
CREATE OR REPLACE FUNCTION fbn_check_journal_balanced() RETURNS trigger AS $$
DECLARE
    v_entry_id UUID;
    v_debit    NUMERIC(19,2);
    v_credit   NUMERIC(19,2);
    v_lines    INT;
    v_hd       NUMERIC(19,2);
    v_hc       NUMERIC(19,2);
BEGIN
    IF TG_TABLE_NAME = 'journal_entries' THEN
        v_entry_id := (to_jsonb(NEW) ->> 'id')::uuid;
    ELSE
        v_entry_id := (to_jsonb(NEW) ->> 'journal_entry_id')::uuid;
    END IF;
    SELECT COALESCE(SUM(debit_amount),0), COALESCE(SUM(credit_amount),0), COUNT(*)
      INTO v_debit, v_credit, v_lines
      FROM journal_entry_lines WHERE journal_entry_id = v_entry_id;
    SELECT total_debit, total_credit INTO v_hd, v_hc FROM journal_entries WHERE id = v_entry_id;
    IF v_lines < 2 OR v_debit <> v_credit OR v_debit <> v_hd OR v_credit <> v_hc THEN
        RAISE EXCEPTION 'FBN_UNBALANCED: journal entry % is not balanced (lines=%, debit=%, credit=%, header=%/%)',
            v_entry_id, v_lines, v_debit, v_credit, v_hd, v_hc USING ERRCODE = 'P0001';
    END IF;
    RETURN NULL;
END;
$$ LANGUAGE plpgsql;

CREATE CONSTRAINT TRIGGER trg_journal_entry_balanced AFTER INSERT ON journal_entries
    DEFERRABLE INITIALLY DEFERRED FOR EACH ROW EXECUTE FUNCTION fbn_check_journal_balanced();
CREATE CONSTRAINT TRIGGER trg_journal_line_balanced AFTER INSERT ON journal_entry_lines
    DEFERRABLE INITIALLY DEFERRED FOR EACH ROW EXECUTE FUNCTION fbn_check_journal_balanced();

-- No booking/reservation may push an asset past its capacity (backstop for application locking).
CREATE OR REPLACE FUNCTION fbn_check_asset_capacity() RETURNS trigger AS $$
DECLARE
    v_capacity INT;
    v_peak     INT;
BEGIN
    IF NEW.status NOT IN ('RESERVED','BLOCKED') THEN
        RETURN NEW;
    END IF;
    SELECT total_quantity INTO v_capacity FROM assets WHERE id = NEW.asset_id FOR UPDATE;
    -- peak concurrent usage among reservations overlapping the new one, evaluated at each start point
    SELECT COALESCE(MAX(load), 0) INTO v_peak FROM (
        SELECT p.t, SUM(a.quantity_reserved) AS load
          FROM (SELECT GREATEST(start_time, NEW.start_time) AS t
                  FROM availability
                 WHERE asset_id = NEW.asset_id AND status IN ('RESERVED','BLOCKED')
                   AND start_time < NEW.end_time AND end_time > NEW.start_time
                UNION SELECT NEW.start_time) p
          JOIN availability a
            ON a.asset_id = NEW.asset_id AND a.status IN ('RESERVED','BLOCKED')
           AND a.start_time <= p.t AND a.end_time > p.t
         GROUP BY p.t) s;
    IF v_peak > v_capacity THEN
        RAISE EXCEPTION 'FBN_OVERBOOKED: asset % capacity % exceeded (peak %)', NEW.asset_id, v_capacity, v_peak
            USING ERRCODE = 'P0001';
    END IF;
    RETURN NEW;
END;
$$ LANGUAGE plpgsql;

CREATE CONSTRAINT TRIGGER trg_availability_capacity AFTER INSERT OR UPDATE ON availability
    DEFERRABLE INITIALLY DEFERRED FOR EACH ROW EXECUTE FUNCTION fbn_check_asset_capacity();
