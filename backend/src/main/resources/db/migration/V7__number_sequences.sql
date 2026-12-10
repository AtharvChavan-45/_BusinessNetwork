-- Human-readable document numbers (BK-2026-000001 etc.) come from DB sequences: gap-tolerant, concurrency-safe.
CREATE SEQUENCE seq_booking START 1;
CREATE SEQUENCE seq_payment START 1;
CREATE SEQUENCE seq_transaction START 1;
CREATE SEQUENCE seq_journal START 1;
CREATE SEQUENCE seq_expense START 1;
CREATE SEQUENCE seq_refund START 1;
CREATE SEQUENCE seq_complaint START 1;
CREATE SEQUENCE seq_customer START 1;
CREATE SEQUENCE seq_worker START 1;
CREATE SEQUENCE seq_shareholder START 1;
CREATE SEQUENCE seq_asset START 1;
CREATE SEQUENCE seq_certificate START 1;
DROP SEQUENCE IF EXISTS document_number_seq;
