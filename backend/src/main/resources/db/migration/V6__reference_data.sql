-- =====================================================================
-- V6: Reference / configuration data required in every environment.
-- (Fictional demo users & transactions are created separately by the
--  dev-only DemoDataSeeder, never by migrations.)
-- =====================================================================

INSERT INTO roles (role_name, description) VALUES
 ('SUPER_ADMIN', 'Full platform administration; cannot bypass approval workflows'),
 ('ADMIN',       'Operations administration: customers, workers, services, bookings, expenses'),
 ('SHAREHOLDER', 'Member holding legally recorded shares; votes on decisions; views company finances'),
 ('WORKER',      'Employee / contractor performing operational work'),
 ('CUSTOMER',    'Customer booking services'),
 ('ACCOUNTANT',  'Accounting, reconciliation, monthly closing and statutory reporting');

-- Temporary company record (final name to be decided). Statutory identifiers left blank until incorporation.
INSERT INTO company (id, company_name, registered_address, status, authorized_capital)
VALUES ('00000000-0000-0000-0000-000000000001', 'Friends Business Private Limited',
        'To be updated after incorporation', 'INCORPORATION_PENDING', 1500000.00);

INSERT INTO share_classes (id, company_id, class_name, face_value, voting_rights, dividend_rights, authorized_shares)
VALUES ('00000000-0000-0000-0000-0000000000c1', '00000000-0000-0000-0000-000000000001',
        'Equity Shares', 10.00, TRUE, TRUE, 150000);

-- Internal approval policy. NOTE: these are INTERNAL governance thresholds; they never override
-- mandatory requirements of the Companies Act, 2013, the Articles, or powers reserved to the Board.
INSERT INTO approval_policies (decision_type, required_percentage, delegated_limit, voting_period_days,
                               requires_board_resolution, requires_shareholder_resolution, statutory_note, description) VALUES
 ('BUSINESS_PROPOSAL',   80.00, NULL,      7, TRUE,  FALSE, 'Commencing a new line of business may require the objects clause in the MoA to permit it; check before establishing.', 'Starting a new business under the company'),
 ('EXPENSE',             80.00, 10000.00,  5, FALSE, FALSE, 'Routine expenses up to the delegated limit can be approved by an ADMIN/ACCOUNTANT.', 'Operational expenses above the delegated limit'),
 ('ASSET_PURCHASE',      80.00, 25000.00,  7, TRUE,  FALSE, 'Major capital purchases should be authorised by a Board resolution.', 'Purchase of capital assets'),
 ('SHARE_ALLOTMENT',     80.00, NULL,     14, TRUE,  TRUE,  'Allotment requires Board approval, compliance with Sec. 42/62 as applicable, filing of PAS-3 and updating the register of members. The platform records the event only after these are evidenced.', 'Issue of new shares'),
 ('SHARE_TRANSFER',      80.00, NULL,     14, TRUE,  FALSE, 'Transfer requires an executed instrument (SH-4), stamp duty, compliance with the Articles (pre-emption/restrictions) and Board registration.', 'Transfer of shares between members'),
 ('SHARE_CANCELLATION',  80.00, NULL,     14, TRUE,  TRUE,  'Reduction/cancellation of capital follows Sec. 66 / buy-back rules (Sec. 68) and may require Tribunal or special resolution.', 'Cancellation / buy-back of shares'),
 ('PROFIT_DISTRIBUTION', 80.00, NULL,      7, TRUE,  FALSE, 'Interim dividend is declared by the Board; final dividend is declared at the AGM on Board recommendation (Sec. 123). Distribution only out of profits after depreciation and transfer to reserves.', 'Dividend distribution'),
 ('JOURNAL_CORRECTION',  80.00, NULL,      5, FALSE, FALSE, 'Corrections are recorded as reversal + replacement; the original is never altered.', 'Correction of a posted journal entry'),
 ('GENERAL',             80.00, NULL,      7, FALSE, FALSE, NULL, 'Other major internal decisions');

INSERT INTO system_settings (setting_key, setting_value, description) VALUES
 ('closing.tax_rate_percent',         '25.17', 'Estimated income-tax provision rate used in monthly closing (Sec. 115BAA effective rate). Confirm with your CA.'),
 ('closing.reserve_percent',          '10.00', 'Percentage of post-tax profit retained as reserve before computing distributable profit.'),
 ('distribution.tds_rate_percent',    '10.00', 'TDS rate on dividends to resident individuals (Sec. 194). Confirm thresholds with your CA.'),
 ('distribution.tds_threshold',       '5000.00', 'Dividend amount per shareholder per financial year above which TDS applies.'),
 ('booking.min_hours',                '1', 'Minimum booking duration in hours'),
 ('booking.max_days_ahead',           '365', 'How far ahead customers can book');

-- Chart of accounts
INSERT INTO chart_of_accounts (company_id, account_code, account_name, account_type, normal_balance, is_system)
SELECT '00000000-0000-0000-0000-000000000001', code, name, type, nb, TRUE FROM (VALUES
 ('1000','Cash in Hand','ASSET','DEBIT'),
 ('1010','Bank Account','ASSET','DEBIT'),
 ('1020','UPI Collections','ASSET','DEBIT'),
 ('1030','Payment Gateway Clearing','ASSET','DEBIT'),
 ('1100','Accounts Receivable','ASSET','DEBIT'),
 ('1200','Fixed Assets - Equipment & Vehicles','ASSET','DEBIT'),
 ('1210','Accumulated Depreciation','ASSET','CREDIT'),
 ('2000','Accounts Payable','LIABILITY','CREDIT'),
 ('2100','Salaries Payable','LIABILITY','CREDIT'),
 ('2200','Dividend Payable','LIABILITY','CREDIT'),
 ('2300','TDS Payable','LIABILITY','CREDIT'),
 ('2400','Loans from Shareholders','LIABILITY','CREDIT'),
 ('2500','Share Application Money Pending Allotment','LIABILITY','CREDIT'),
 ('2700','Provision for Income Tax','LIABILITY','CREDIT'),
 ('3000','Equity Share Capital','EQUITY','CREDIT'),
 ('3100','Securities Premium','EQUITY','CREDIT'),
 ('3200','Retained Earnings','EQUITY','CREDIT'),
 ('3300','General Reserve','EQUITY','CREDIT'),
 ('4000','Service Revenue','REVENUE','CREDIT'),
 ('4100','Other Income','REVENUE','CREDIT'),
 ('4900','Sales Returns & Refunds','REVENUE','DEBIT'),
 ('5000','Salaries & Wages','EXPENSE','DEBIT'),
 ('5100','Maintenance & Repairs','EXPENSE','DEBIT'),
 ('5200','Depreciation Expense','EXPENSE','DEBIT'),
 ('5300','Fuel','EXPENSE','DEBIT'),
 ('5400','Rent','EXPENSE','DEBIT'),
 ('5500','Utilities','EXPENSE','DEBIT'),
 ('5600','Supplies','EXPENSE','DEBIT'),
 ('5700','Transport','EXPENSE','DEBIT'),
 ('5800','Professional Fees','EXPENSE','DEBIT'),
 ('5810','Insurance','EXPENSE','DEBIT'),
 ('5820','Marketing','EXPENSE','DEBIT'),
 ('5830','Taxes & Fees','EXPENSE','DEBIT'),
 ('5900','Other Expenses','EXPENSE','DEBIT'),
 ('6000','Income Tax Expense','EXPENSE','DEBIT')
) AS t(code, name, type, nb);

INSERT INTO financial_accounts (company_id, account_name, account_type, ledger_account_id)
SELECT '00000000-0000-0000-0000-000000000001', n, t, (SELECT id FROM chart_of_accounts WHERE account_code = c)
FROM (VALUES ('Cash Box','CASH','1000'), ('Company Bank Account','BANK','1010'),
             ('UPI Collection','UPI','1020'), ('Online Payment Gateway','PAYMENT_GATEWAY','1030')) AS v(n, t, c);

INSERT INTO business_categories (name, description) VALUES
 ('Digital Services','Digital service centre, online forms, printing'),
 ('Agriculture','Mushroom farming and other farming activity'),
 ('Wedding & Event Rental','Chairs, tables, vessels, lighting, sound, stage, coolers, generators'),
 ('Agricultural Machinery Rental','Tractor, rotavator, cultivator, drone spraying'),
 ('Transport & Heavy Vehicles','Vehicle, JCB, truck, concrete mixer rental'),
 ('Retail Shop','Fertilizer and agricultural tools shop');
