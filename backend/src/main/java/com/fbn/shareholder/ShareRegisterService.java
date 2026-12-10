package com.fbn.shareholder;

import com.fbn.approval.ApprovalDecidedEvent;
import com.fbn.approval.ApprovalEntities.Approval;
import com.fbn.approval.ApprovalService;
import com.fbn.approval.ApprovalType;
import com.fbn.audit.AuditService;
import com.fbn.auth.AuthService;
import com.fbn.blockchain.BlockchainOutboxService;
import com.fbn.common.ApiException;
import com.fbn.common.Money;
import com.fbn.common.NumberGenerator;
import com.fbn.config.FbnProperties;
import com.fbn.document.Document;
import com.fbn.document.DocumentRepository;
import com.fbn.finance.Accounts;
import com.fbn.finance.LedgerService;
import com.fbn.finance.LedgerService.Line;
import com.fbn.notification.NotificationService;
import com.fbn.notification.NotificationType;
import com.fbn.security.AuthUser;
import com.fbn.security.CurrentUser;
import com.fbn.security.FieldEncryptor;
import com.fbn.shareholder.ShareEntities.*;
import com.fbn.shareholder.ShareRepositories.*;
import com.fbn.shareholder.ShareholderDtos.*;
import com.fbn.user.RoleName;
import com.fbn.user.UserRepository;
import org.springframework.context.event.EventListener;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.util.*;

/**
 * Share register: shareholders, investments, allotments, transfers.
 *
 * Legal model enforced here:
 *  - Money received (investment) is recorded as share application money / loan. It NEVER changes ownership.
 *  - Ownership changes only through ALLOTMENT / TRANSFER share transactions that are (1) approved under the internal
 *    policy, and then (2) RECORDED with an effective date and a supporting statutory document (Board resolution,
 *    transfer instrument). Only then do effective-dated shareholdings change.
 *  - Nobody can edit ownership percentages; DB triggers reject direct edits of the register.
 */
@Service
public class ShareRegisterService {
    private static final Set<String> RECEIVABLE_TYPES = Set.of("SHARE_APPLICATION_MONEY", "SHAREHOLDER_LOAN");

    private final ShareholderRepository shareholders;
    private final ShareClassRepository classes;
    private final InvestmentRepository investments;
    private final ShareTransactionRepository shareTx;
    private final ShareholdingRepository holdings;
    private final ShareTransferRepository transfers;
    private final ApprovalService approvals;
    private final LedgerService ledger;
    private final AuditService audit;
    private final BlockchainOutboxService outbox;
    private final NotificationService notifications;
    private final NumberGenerator numbers;
    private final UserRepository users;
    private final AuthService auth;
    private final FieldEncryptor encryptor;
    private final DocumentRepository documents;
    private final OwnershipService ownership;
    private final FbnProperties props;

    public ShareRegisterService(ShareholderRepository shareholders, ShareClassRepository classes, InvestmentRepository investments,
                                ShareTransactionRepository shareTx, ShareholdingRepository holdings, ShareTransferRepository transfers,
                                ApprovalService approvals, LedgerService ledger, AuditService audit, BlockchainOutboxService outbox,
                                NotificationService notifications, NumberGenerator numbers, UserRepository users, AuthService auth,
                                FieldEncryptor encryptor, DocumentRepository documents, OwnershipService ownership, FbnProperties props) {
        this.shareholders = shareholders;
        this.classes = classes;
        this.investments = investments;
        this.shareTx = shareTx;
        this.holdings = holdings;
        this.transfers = transfers;
        this.approvals = approvals;
        this.ledger = ledger;
        this.audit = audit;
        this.outbox = outbox;
        this.notifications = notifications;
        this.numbers = numbers;
        this.users = users;
        this.auth = auth;
        this.encryptor = encryptor;
        this.documents = documents;
        this.ownership = ownership;
        this.props = props;
    }

    public static final UUID DEFAULT_CLASS = UUID.fromString("00000000-0000-0000-0000-0000000000c1");

    // ------------------------------------------------------------------ shareholders
    @Transactional
    public Shareholder register(RegisterShareholderRequest r) {
        var user = users.findById(r.userId()).orElseThrow(() -> ApiException.notFound("User"));
        if (shareholders.findByUserId(r.userId()).isPresent()) throw ApiException.conflict("This person is already registered as a shareholder");
        Shareholder s = new Shareholder();
        s.setCompanyId(props.companyId());
        s.setUserId(user.getId());
        s.setShareholderCode(numbers.next("SH"));
        s.setShareholderType(r.shareholderType() == null ? "INDIVIDUAL" : r.shareholderType());
        s.setPanEncrypted(encryptor.encrypt(r.pan()));
        s.setAddress(r.address());
        s.setJoinedAt(r.joinedAt());
        s.setStatus("ACTIVE");
        shareholders.save(s);
        auth.grant(user.getId(), RoleName.SHAREHOLDER, CurrentUser.get().id());
        audit.log("SHAREHOLDER_REGISTERED", "Shareholder", s.getId(), Map.of("code", s.getShareholderCode(), "userId", user.getId()));
        return s;
    }

    // ------------------------------------------------------------------ investments (money only)
    @Transactional
    public Investment recordInvestment(InvestmentRequest r) {
        if (!RECEIVABLE_TYPES.contains(r.investmentType())) {
            throw ApiException.rule("Record money received as SHARE_APPLICATION_MONEY (pending allotment) or SHAREHOLDER_LOAN. "
                    + "Share capital is created only when shares are allotted.");
        }
        if (!Set.of("CASH", "UPI", "BANK_TRANSFER", "CHEQUE").contains(r.paymentMethod())) throw ApiException.badRequest("Invalid payment method");
        Shareholder s = shareholders.findById(r.shareholderId()).orElseThrow(() -> ApiException.notFound("Shareholder"));
        BigDecimal amount = Money.round(r.amount());
        Investment inv = new Investment();
        inv.setShareholderId(s.getId());
        inv.setInvestmentType(r.investmentType());
        inv.setAmount(amount);
        inv.setPaymentMethod(r.paymentMethod());
        inv.setPaymentReference(r.paymentReference());
        inv.setInvestmentDate(r.investmentDate() == null ? Instant.now() : r.investmentDate());
        inv.setStatus("SHAREHOLDER_LOAN".equals(r.investmentType()) ? "LOAN_OUTSTANDING" : "PENDING_ALLOTMENT");
        inv.setNotes(r.notes());
        inv.setRecordedBy(CurrentUser.get().id());
        investments.save(inv);

        var money = ledger.moneyAccountFor(r.paymentMethod());
        String credit = "SHAREHOLDER_LOAN".equals(r.investmentType()) ? Accounts.SHAREHOLDER_LOANS : Accounts.SHARE_APPLICATION_MONEY;
        String desc = ("SHAREHOLDER_LOAN".equals(r.investmentType()) ? "Loan received from " : "Share application money from ") + s.getShareholderCode();
        var posted = ledger.post(new LedgerService.TxSpec("SHAREHOLDER_LOAN".equals(r.investmentType()) ? "SHAREHOLDER_LOAN" : "CAPITAL_RECEIPT",
                        "IN", amount, r.paymentMethod(), money.financialAccountId(), null, r.paymentReference(), r.investmentType(), desc,
                        null, null, inv.getInvestmentDate()),
                desc, LocalDate.ofInstant(inv.getInvestmentDate(), props.zone()), "Investment", inv.getId(),
                List.of(Line.dr(money.ledgerCode(), amount, null, desc), Line.cr(credit, amount, null, desc)));
        inv.setTransactionId(posted.transactionId());
        audit.log("INVESTMENT_RECORDED", "Investment", inv.getId(), Map.of("shareholder", s.getShareholderCode(),
                "amount", amount, "type", r.investmentType()));
        notifications.notify(s.getUserId(), NotificationType.PAYMENT_RECEIVED, "Investment received",
                "₹" + amount.toPlainString() + " recorded as " + r.investmentType().replace('_', ' ').toLowerCase()
                        + ". Ownership changes only after shares are formally allotted.", "/shareholder/investments");
        return inv;
    }

    // ------------------------------------------------------------------ allotment
    @Transactional
    public ShareTransaction requestAllotment(AllotmentRequest r) {
        Shareholder s = shareholders.findById(r.shareholderId()).orElseThrow(() -> ApiException.notFound("Shareholder"));
        UUID classId = r.shareClassId() == null ? DEFAULT_CLASS : r.shareClassId();
        ShareClass cls = classes.findForUpdate(classId).orElseThrow(() -> ApiException.notFound("Share class"));
        BigDecimal price = Money.round(r.pricePerShare());
        if (price.compareTo(cls.getFaceValue()) < 0) {
            throw ApiException.rule("Shares cannot be issued below face value (₹" + cls.getFaceValue() + ") — Companies Act, 2013 s.53");
        }
        if (cls.getAuthorizedShares() != null) {
            long issuedOrPending = shareTx.allottedOrPending(classId) - shareTx.cancelled(classId);
            if (issuedOrPending + r.numberOfShares() > cls.getAuthorizedShares()) {
                throw ApiException.rule("Allotment would exceed authorised capital (" + cls.getAuthorizedShares() + " shares). "
                        + "Increase authorised capital first (MoA alteration, SH-7).");
            }
        }
        BigDecimal amount = price.multiply(BigDecimal.valueOf(r.numberOfShares())).setScale(2);
        Investment inv = investments.findById(r.investmentId()).orElseThrow(() -> ApiException.notFound("Investment"));
        if (!inv.getShareholderId().equals(s.getId())) throw ApiException.rule("The investment belongs to a different shareholder");
        if (!"PENDING_ALLOTMENT".equals(inv.getStatus())) throw ApiException.rule("This investment is not pending allotment");
        if (inv.getAmount().compareTo(amount) != 0) {
            throw ApiException.rule("Allotment consideration ₹" + amount + " must equal the application money received ₹" + inv.getAmount());
        }

        ShareTransaction t = new ShareTransaction();
        t.setShareholderId(s.getId());
        t.setShareClassId(classId);
        t.setTransactionType("ALLOTMENT");
        t.setNumberOfShares(r.numberOfShares());
        t.setPricePerShare(price);
        t.setAmount(amount);
        t.setTransactionDate(Instant.now());
        t.setInvestmentId(inv.getId());
        t.setRequestedBy(CurrentUser.get().id());
        t.setNotes(r.notes());

        boolean subscriberShares = ownership.votingSharesOn(LocalDate.now(props.zone())).isEmpty();
        if (subscriberShares) {
            // First issue: subscribers to the Memorandum at incorporation. No members exist to vote; the evidence is the
            // incorporation document set, which must be attached when recording.
            t.setStatus("APPROVED");
            t.setNotes(Objects.toString(r.notes(), "") + " [Subscriber shares at incorporation — no prior members to vote]");
            shareTx.save(t);
        } else {
            t.setStatus("PENDING_APPROVAL");
            shareTx.save(t);
            String holder = users.findById(s.getUserId()).map(u -> u.getFullName()).orElse(s.getShareholderCode());
            Approval a = approvals.open(ApprovalType.SHARE_ALLOTMENT, t.getId(),
                    "Allot " + r.numberOfShares() + " shares to " + holder,
                    "Allotment of " + r.numberOfShares() + " " + cls.getClassName() + " at ₹" + price + " per share (total ₹" + amount
                            + ") against application money already received. Existing holdings will be diluted proportionally.",
                    amount);
            t.setApprovalId(a.getId());
        }
        audit.log("ALLOTMENT_REQUESTED", "ShareTransaction", t.getId(), Map.of("shareholder", s.getShareholderCode(),
                "shares", r.numberOfShares(), "price", price, "status", t.getStatus()));
        return t;
    }

    @Transactional
    public ShareTransaction recordAllotment(UUID shareTxId, RecordAllotmentRequest r) {
        AuthUser me = CurrentUser.get();
        ShareTransaction t = shareTx.findById(shareTxId).orElseThrow(() -> ApiException.notFound("Share transaction"));
        if (!"ALLOTMENT".equals(t.getTransactionType())) throw ApiException.badRequest("Not an allotment");
        if (!"APPROVED".equals(t.getStatus())) throw ApiException.rule("Only approved allotments can be recorded (current status " + t.getStatus() + ")");
        if (r.effectiveDate().isAfter(LocalDate.now(props.zone()))) throw ApiException.rule("Effective date cannot be in the future");
        Document doc = documents.findById(r.resolutionDocumentId()).orElseThrow(() -> ApiException.notFound("Resolution document"));
        if (!Set.of("BOARD_RESOLUTION", "SHARE_ALLOTMENT_RECORD", "SHAREHOLDER_RESOLUTION", "CERTIFICATE_OF_INCORPORATION",
                "MEMORANDUM_OF_ASSOCIATION").contains(doc.getDocumentType())) {
            throw ApiException.rule("Attach the Board resolution / allotment record (e.g. PAS-3) as evidence");
        }
        ShareClass cls = classes.findForUpdate(t.getShareClassId()).orElseThrow();
        long from = shareTx.maxDistinctive(cls.getId()) + 1;
        t.setDistinctiveFrom(from);
        t.setDistinctiveTo(from + t.getNumberOfShares() - 1);
        t.setCertificateNumber(r.certificateNumber() == null || r.certificateNumber().isBlank() ? numbers.next("CERT") : r.certificateNumber());
        t.setEffectiveDate(r.effectiveDate());
        t.setResolutionDocumentId(doc.getId());
        t.setRecordedBy(me.id());
        t.setStatus("RECORDED");
        shareTx.saveAndFlush(t);
        applyHoldingChange(t.getShareholderId(), cls.getId(), t.getNumberOfShares(), r.effectiveDate(), t.getId(), t.getPricePerShare());

        Investment inv = investments.findById(t.getInvestmentId()).orElseThrow();
        inv.setStatus("ALLOTTED");
        BigDecimal capital = cls.getFaceValue().multiply(BigDecimal.valueOf(t.getNumberOfShares())).setScale(2);
        BigDecimal premium = t.getAmount().subtract(capital);
        Shareholder s = shareholders.findById(t.getShareholderId()).orElseThrow();
        String desc = "Allotment of " + t.getNumberOfShares() + " shares to " + s.getShareholderCode() + " (cert " + t.getCertificateNumber() + ")";
        List<Line> lines = new ArrayList<>(List.of(Line.dr(Accounts.SHARE_APPLICATION_MONEY, t.getAmount(), null, desc),
                Line.cr(Accounts.SHARE_CAPITAL, capital, null, desc)));
        if (premium.signum() > 0) lines.add(Line.cr(Accounts.SECURITIES_PREMIUM, premium, null, desc + " — premium"));
        ledger.post(null, desc, r.effectiveDate(), "ShareTransaction", t.getId(), lines);

        outbox.record("SHARE_ALLOTMENT", "ShareTransaction", t.getId(), Map.of("shareholderId", s.getId().toString(),
                "shares", t.getNumberOfShares(), "pricePerShare", t.getPricePerShare().toPlainString(),
                "effectiveDate", r.effectiveDate().toString(), "certificate", t.getCertificateNumber(),
                "evidenceSha256", doc.getSha256(), "approvalId", String.valueOf(t.getApprovalId())));
        audit.log("ALLOTMENT_RECORDED", "ShareTransaction", t.getId(), Map.of("certificate", t.getCertificateNumber(),
                "effectiveDate", r.effectiveDate(), "distinctive", t.getDistinctiveFrom() + "-" + t.getDistinctiveTo()));
        notifications.notify(s.getUserId(), NotificationType.SHARE_REGISTER_UPDATE, "Shares allotted",
                t.getNumberOfShares() + " shares recorded in your name effective " + r.effectiveDate(), "/shareholder/ownership");
        return t;
    }

    // ------------------------------------------------------------------ transfers
    @Transactional
    public ShareTransfer requestTransfer(TransferRequest r) {
        AuthUser me = CurrentUser.get();
        Shareholder from = shareholders.findById(r.fromShareholderId()).orElseThrow(() -> ApiException.notFound("Transferor"));
        Shareholder to = shareholders.findById(r.toShareholderId()).orElseThrow(() -> ApiException.notFound("Transferee"));
        if (from.getId().equals(to.getId())) throw ApiException.badRequest("Transferor and transferee must differ");
        if (!me.isAdmin() && !me.id().equals(from.getUserId())) throw ApiException.forbidden("You can only transfer your own shares");
        UUID classId = r.shareClassId() == null ? DEFAULT_CLASS : r.shareClassId();
        long held = ownership.sharesHeld(from.getId(), classId, LocalDate.now(props.zone()));
        if (held < r.numberOfShares()) throw ApiException.rule("Transferor holds only " + held + " shares of this class");
        ShareTransfer tr = new ShareTransfer();
        tr.setFromShareholderId(from.getId());
        tr.setToShareholderId(to.getId());
        tr.setShareClassId(classId);
        tr.setNumberOfShares(r.numberOfShares());
        tr.setConsiderationAmount(Money.round(r.considerationAmount()));
        tr.setRequestedBy(me.id());
        tr.setStatus("PENDING_APPROVAL");
        tr.setNotes(r.notes());
        transfers.save(tr);
        String fromName = name(from), toName = name(to);
        Approval a = approvals.open(ApprovalType.SHARE_TRANSFER, tr.getId(),
                "Transfer " + r.numberOfShares() + " shares: " + fromName + " → " + toName,
                "Consideration ₹" + tr.getConsiderationAmount() + " payable between the members (not company money). "
                        + "Requires an executed transfer instrument and stamp duty before registration.", tr.getConsiderationAmount());
        tr.setApprovalId(a.getId());
        audit.log("TRANSFER_REQUESTED", "ShareTransfer", tr.getId(), Map.of("from", from.getShareholderCode(), "to", to.getShareholderCode(),
                "shares", r.numberOfShares()));
        return tr;
    }

    @Transactional
    public ShareTransfer recordTransfer(UUID transferId, RecordTransferRequest r) {
        AuthUser me = CurrentUser.get();
        ShareTransfer tr = transfers.findById(transferId).orElseThrow(() -> ApiException.notFound("Share transfer"));
        if (!"APPROVED".equals(tr.getStatus())) throw ApiException.rule("Only approved transfers can be registered");
        if (!r.stampDutyPaid()) throw ApiException.rule("Stamp duty must be paid on the transfer instrument before registration");
        if (r.transferDate().isAfter(LocalDate.now(props.zone()))) throw ApiException.rule("Transfer date cannot be in the future");
        Document instrument = documents.findById(r.instrumentDocumentId()).orElseThrow(() -> ApiException.notFound("Transfer instrument"));
        if (!"SHARE_TRANSFER_RECORD".equals(instrument.getDocumentType())) throw ApiException.rule("Attach the executed transfer instrument (SH-4) as a SHARE_TRANSFER_RECORD document");
        long held = ownership.sharesHeld(tr.getFromShareholderId(), tr.getShareClassId(), r.transferDate());
        if (held < tr.getNumberOfShares()) throw ApiException.rule("Transferor no longer holds enough shares on the transfer date");

        tr.setTransferDate(r.transferDate());
        tr.setInstrumentDocumentId(instrument.getId());
        tr.setStampDutyPaid(true);
        tr.setRecordedBy(me.id());
        tr.setStatus("RECORDED");
        ShareTransaction out = movement(tr, tr.getFromShareholderId(), "TRANSFER_OUT", r);
        ShareTransaction in = movement(tr, tr.getToShareholderId(), "TRANSFER_IN", r);
        applyHoldingChange(tr.getFromShareholderId(), tr.getShareClassId(), -tr.getNumberOfShares(), r.transferDate(), out.getId(), null);
        applyHoldingChange(tr.getToShareholderId(), tr.getShareClassId(), tr.getNumberOfShares(), r.transferDate(), in.getId(), null);
        outbox.record("SHARE_TRANSFER", "ShareTransfer", tr.getId(), Map.of("from", tr.getFromShareholderId().toString(),
                "to", tr.getToShareholderId().toString(), "shares", tr.getNumberOfShares(), "date", r.transferDate().toString(),
                "instrumentSha256", instrument.getSha256(), "approvalId", tr.getApprovalId().toString()));
        audit.log("TRANSFER_RECORDED", "ShareTransfer", tr.getId(), Map.of("date", r.transferDate(), "shares", tr.getNumberOfShares()));
        for (UUID sh : List.of(tr.getFromShareholderId(), tr.getToShareholderId())) {
            shareholders.findById(sh).ifPresent(s -> notifications.notify(s.getUserId(), NotificationType.SHARE_REGISTER_UPDATE,
                    "Share transfer registered", tr.getNumberOfShares() + " shares transferred effective " + r.transferDate(), "/shareholder/ownership"));
        }
        return tr;
    }

    private ShareTransaction movement(ShareTransfer tr, UUID holder, String type, RecordTransferRequest r) {
        ShareTransaction t = new ShareTransaction();
        t.setShareholderId(holder);
        t.setShareClassId(tr.getShareClassId());
        t.setTransactionType(type);
        t.setNumberOfShares(tr.getNumberOfShares());
        BigDecimal pps = tr.getConsiderationAmount().divide(BigDecimal.valueOf(tr.getNumberOfShares()), 2, java.math.RoundingMode.HALF_UP);
        t.setPricePerShare(pps);
        t.setAmount(tr.getConsiderationAmount());
        t.setTransactionDate(Instant.now());
        t.setEffectiveDate(r.transferDate());
        t.setApprovalId(tr.getApprovalId());
        t.setShareTransferId(tr.getId());
        t.setResolutionDocumentId(r.resolutionDocumentId() == null ? tr.getInstrumentDocumentId() : r.resolutionDocumentId());
        t.setRequestedBy(tr.getRequestedBy());
        t.setRecordedBy(CurrentUser.get().id());
        t.setStatus("RECORDED");
        return shareTx.saveAndFlush(t);
    }

    /** Closes the current effective-dated holding row and opens a new one. The only way holdings ever change. */
    private void applyHoldingChange(UUID shareholderId, UUID classId, long delta, LocalDate effective, UUID sourceTx, BigDecimal price) {
        Optional<Shareholding> cur = holdings.findCurrentForUpdate(shareholderId, classId);
        long before = cur.map(Shareholding::getNumberOfShares).orElse(0L);
        if (cur.isPresent() && effective.isBefore(cur.get().getEffectiveFrom())) {
            throw ApiException.rule("Effective date " + effective + " is before the holder's latest register entry (" + cur.get().getEffectiveFrom() + ")");
        }
        long after = before + delta;
        if (after < 0) throw ApiException.rule("Holding cannot become negative");
        cur.ifPresent(h -> {
            h.setStatus("HISTORICAL");
            h.setEffectiveTo(effective.minusDays(1));
            holdings.saveAndFlush(h);
        });
        Shareholding n = new Shareholding();
        n.setShareholderId(shareholderId);
        n.setShareClassId(classId);
        n.setNumberOfShares(after);
        n.setIssuePrice(price);
        n.setEffectiveFrom(effective);
        n.setStatus("CURRENT");
        n.setSourceShareTransactionId(sourceTx);
        holdings.saveAndFlush(n);
    }

    // ------------------------------------------------------------------ approval outcomes
    @EventListener
    public void onDecision(ApprovalDecidedEvent e) {
        if (e.type() == ApprovalType.SHARE_ALLOTMENT) {
            shareTx.findById(e.referenceId()).filter(t -> "PENDING_APPROVAL".equals(t.getStatus())).ifPresent(t -> {
                t.setStatus(e.approved() ? "APPROVED" : ("CANCELLED".equals(e.outcome()) ? "CANCELLED" : "REJECTED"));
                shareTx.save(t);
            });
        } else if (e.type() == ApprovalType.SHARE_TRANSFER) {
            transfers.findById(e.referenceId()).filter(t -> "PENDING_APPROVAL".equals(t.getStatus())).ifPresent(t -> {
                t.setStatus(e.approved() ? "APPROVED" : ("CANCELLED".equals(e.outcome()) ? "CANCELLED" : "REJECTED"));
                transfers.save(t);
            });
        }
    }

    private String name(Shareholder s) {
        return users.findById(s.getUserId()).map(u -> u.getFullName()).orElse(s.getShareholderCode());
    }
}
