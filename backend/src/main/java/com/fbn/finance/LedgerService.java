package com.fbn.finance;

import com.fbn.blockchain.BlockchainOutboxService;
import com.fbn.common.ApiException;
import com.fbn.common.Money;
import com.fbn.common.NumberGenerator;
import com.fbn.config.FbnProperties;
import com.fbn.finance.FinanceRepositories.*;
import com.fbn.security.CurrentUser;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.util.*;

/**
 * The single entry point for writing to the books. Every posting is a balanced double-entry journal
 * (validated here AND by a deferred database constraint) and is immutable once committed.
 */
@Service
public class LedgerService {
    private final ChartAccountRepository accounts;
    private final FinancialAccountRepository moneyAccounts;
    private final TransactionRepository transactions;
    private final JournalEntryRepository entries;
    private final JournalLineRepository lines;
    private final NumberGenerator numbers;
    private final FbnProperties props;
    private final BlockchainOutboxService outbox;

    public LedgerService(ChartAccountRepository accounts, FinancialAccountRepository moneyAccounts,
                         TransactionRepository transactions, JournalEntryRepository entries, JournalLineRepository lines,
                         NumberGenerator numbers, FbnProperties props, BlockchainOutboxService outbox) {
        this.accounts = accounts;
        this.moneyAccounts = moneyAccounts;
        this.transactions = transactions;
        this.entries = entries;
        this.lines = lines;
        this.numbers = numbers;
        this.props = props;
        this.outbox = outbox;
    }

    public record Line(String accountCode, UUID businessId, BigDecimal debit, BigDecimal credit, String description) {
        public static Line dr(String code, BigDecimal amt, UUID businessId, String desc) { return new Line(code, businessId, Money.round(amt), Money.ZERO, desc); }
        public static Line cr(String code, BigDecimal amt, UUID businessId, String desc) { return new Line(code, businessId, Money.ZERO, Money.round(amt), desc); }
    }

    /** Money-movement metadata (optional) for the transactions table. */
    public record TxSpec(String type, String direction, BigDecimal amount, String paymentMethod, UUID financialAccountId,
                         UUID businessId, String reference, String category, String description, UUID approvalId,
                         UUID receiptDocumentId, Instant transactionDate) {}

    public record Posted(UUID transactionId, String transactionNumber, UUID journalEntryId, String entryNumber) {}

    @Transactional(propagation = Propagation.MANDATORY)
    public Posted post(TxSpec tx, String description, LocalDate entryDate, String sourceType, UUID sourceId, List<Line> jeLines) {
        return post(tx, description, entryDate, sourceType, sourceId, jeLines, null, null, null);
    }

    @Transactional(propagation = Propagation.MANDATORY)
    public Posted post(TxSpec tx, String description, LocalDate entryDate, String sourceType, UUID sourceId, List<Line> jeLines,
                       UUID reversalOfEntryId, UUID reversalOfTxId, UUID correctionRequestId) {
        UUID actor = CurrentUser.find().map(u -> u.id()).orElseGet(this::systemUser);
        validate(jeLines);
        BigDecimal total = jeLines.stream().map(Line::debit).reduce(Money.ZERO, BigDecimal::add);

        FinancialTransaction t = null;
        if (tx != null) {
            t = new FinancialTransaction();
            t.setTransactionNumber(numbers.next("TXN"));
            t.setTransactionType(tx.type());
            t.setDirection(tx.direction());
            t.setAmount(Money.round(tx.amount()));
            t.setPaymentMethod(tx.paymentMethod());
            t.setAccountId(tx.financialAccountId());
            t.setBusinessId(tx.businessId());
            t.setReferenceNumber(tx.reference());
            t.setCategory(tx.category());
            t.setDescription(tx.description() == null ? description : tx.description());
            t.setSourceType(sourceType);
            t.setSourceId(sourceId);
            t.setApprovalId(tx.approvalId());
            t.setReceiptDocumentId(tx.receiptDocumentId());
            t.setReversalOfId(reversalOfTxId);
            t.setCreatedBy(actor);
            t.setTransactionDate(tx.transactionDate() == null ? Instant.now() : tx.transactionDate());
            transactions.save(t);
        }

        JournalEntry je = new JournalEntry();
        je.setCompanyId(props.companyId());
        je.setEntryNumber(numbers.next("JE"));
        je.setTransactionId(t == null ? null : t.getId());
        je.setEntryDate(entryDate == null ? LocalDate.now(props.zone()) : entryDate);
        je.setDescription(description);
        je.setTotalDebit(total);
        je.setTotalCredit(total);
        je.setSourceType(sourceType);
        je.setSourceId(sourceId);
        je.setReversalOfEntryId(reversalOfEntryId);
        je.setCorrectionRequestId(correctionRequestId);
        je.setCreatedBy(actor);
        entries.save(je);

        for (Line l : jeLines) {
            JournalEntryLine jl = new JournalEntryLine();
            jl.setJournalEntryId(je.getId());
            jl.setAccountId(account(l.accountCode()).getId());
            jl.setBusinessId(l.businessId());
            boolean debit = l.debit().signum() > 0;
            jl.setEntryType(debit ? "DEBIT" : "CREDIT");
            jl.setDebitAmount(Money.round(l.debit()));
            jl.setCreditAmount(Money.round(l.credit()));
            jl.setDescription(l.description());
            lines.save(jl);
        }
        entries.flush();

        if (t != null) {
            Map<String, Object> payload = new LinkedHashMap<>();
            payload.put("transactionNumber", t.getTransactionNumber());
            payload.put("type", t.getTransactionType());
            payload.put("amount", t.getAmount().toPlainString());
            payload.put("direction", t.getDirection());
            payload.put("journalEntry", je.getEntryNumber());
            payload.put("date", t.getTransactionDate().toString());
            outbox.record("FINANCIAL_TRANSACTION", "Transaction", t.getId(), payload);
        }
        return new Posted(t == null ? null : t.getId(), t == null ? null : t.getTransactionNumber(), je.getId(), je.getEntryNumber());
    }

    /** Creates a mirror-image entry. The original stays untouched; it can only be reversed once (unique constraint). */
    @Transactional(propagation = Propagation.MANDATORY)
    public Posted reverse(UUID journalEntryId, String reason, UUID correctionRequestId) {
        JournalEntry orig = entries.findById(journalEntryId).orElseThrow(() -> ApiException.notFound("Journal entry"));
        if (orig.getReversalOfEntryId() != null) throw ApiException.rule("A reversal entry cannot itself be reversed");
        if (entries.findByReversalOfEntryId(journalEntryId).isPresent()) throw ApiException.conflict("This entry has already been reversed");
        Map<UUID, String> codeById = new HashMap<>();
        accounts.findAll().forEach(a -> codeById.put(a.getId(), a.getAccountCode()));
        List<Line> mirrored = lines.findByJournalEntryId(journalEntryId).stream()
                .map(l -> new Line(codeById.get(l.getAccountId()), l.getBusinessId(), l.getCreditAmount(), l.getDebitAmount(),
                        "Reversal: " + Objects.toString(l.getDescription(), ""))).toList();
        TxSpec tx = null;
        UUID origTx = orig.getTransactionId();
        if (origTx != null) {
            FinancialTransaction ot = transactions.findById(origTx).orElseThrow();
            tx = new TxSpec("REVERSAL", switch (ot.getDirection()) { case "IN" -> "OUT"; case "OUT" -> "IN"; default -> "NONE"; },
                    ot.getAmount(), ot.getPaymentMethod(), ot.getAccountId(), ot.getBusinessId(), ot.getTransactionNumber(),
                    ot.getCategory(), "Reversal of " + ot.getTransactionNumber() + ": " + reason, null, null, Instant.now());
        }
        return post(tx, "Reversal of " + orig.getEntryNumber() + ": " + reason, LocalDate.now(props.zone()), "REVERSAL",
                orig.getId(), mirrored, orig.getId(), origTx, correctionRequestId);
    }

    public ChartAccount account(String code) {
        return accounts.findByAccountCode(code).orElseThrow(() -> new IllegalStateException("Missing ledger account " + code));
    }

    /** Ledger account + money account used for a payment method. */
    public record MoneyAccount(UUID financialAccountId, String ledgerCode) {}

    public MoneyAccount moneyAccountFor(String paymentMethod) {
        String type = switch (paymentMethod) {
            case "CASH" -> "CASH";
            case "UPI" -> "UPI";
            case "CARD", "GATEWAY" -> "PAYMENT_GATEWAY";
            default -> "BANK";
        };
        FinancialAccount fa = moneyAccounts.findFirstByAccountTypeAndStatusOrderByAccountName(type, "ACTIVE")
                .orElseThrow(() -> ApiException.rule("No active " + type + " account is configured"));
        ChartAccount ledger = accounts.findById(fa.getLedgerAccountId()).orElseThrow();
        return new MoneyAccount(fa.getId(), ledger.getAccountCode());
    }

    private void validate(List<Line> jeLines) {
        if (jeLines == null || jeLines.size() < 2) throw ApiException.rule("A journal entry needs at least two lines");
        BigDecimal dr = Money.ZERO, cr = Money.ZERO;
        for (Line l : jeLines) {
            boolean d = l.debit() != null && l.debit().signum() > 0;
            boolean c = l.credit() != null && l.credit().signum() > 0;
            if (d == c) throw ApiException.rule("Each journal line must be either a debit or a credit with a positive amount");
            if ((l.debit() != null && l.debit().signum() < 0) || (l.credit() != null && l.credit().signum() < 0)) {
                throw ApiException.rule("Journal amounts cannot be negative");
            }
            dr = dr.add(Money.nz(l.debit()));
            cr = cr.add(Money.nz(l.credit()));
        }
        if (dr.compareTo(cr) != 0) throw ApiException.rule("Journal entry is not balanced: debit " + dr + " vs credit " + cr);
    }

    public static final UUID SYSTEM_USER_ID = UUID.fromString("00000000-0000-0000-0000-0000000000aa");

    private UUID systemUser() { return SYSTEM_USER_ID; }
}
