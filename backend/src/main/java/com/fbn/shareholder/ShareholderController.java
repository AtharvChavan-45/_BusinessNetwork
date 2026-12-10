package com.fbn.shareholder;

import com.fbn.audit.AuditService;
import com.fbn.common.ApiException;
import com.fbn.company.Company;
import com.fbn.company.CompanyRepository;
import com.fbn.config.FbnProperties;
import com.fbn.finance.FinanceRepositories.TransactionRepository;
import com.fbn.security.AuthUser;
import com.fbn.security.CurrentUser;
import com.fbn.security.FieldEncryptor;
import com.fbn.shareholder.ShareEntities.*;
import com.fbn.shareholder.ShareRepositories.*;
import com.fbn.shareholder.ShareholderDtos.*;
import com.fbn.user.RoleName;
import com.fbn.user.UserRepository;
import com.fbn.user.UserRoleRepository;
import jakarta.validation.Valid;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.http.HttpStatus;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.bind.annotation.*;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.util.*;

@RestController
@RequestMapping("/api")
public class ShareholderController {
    private final ShareRegisterService register;
    private final OwnershipService ownership;
    private final ShareholderRepository shareholders;
    private final InvestmentRepository investments;
    private final ShareTransactionRepository shareTx;
    private final ShareholdingRepository holdings;
    private final ShareTransferRepository transfers;
    private final AgreementRepository agreements;
    private final ExitRequestRepository exits;
    private final ShareClassRepository classes;
    private final UserRepository users;
    private final UserRoleRepository userRoles;
    private final TransactionRepository transactions;
    private final CompanyRepository companies;
    private final FieldEncryptor encryptor;
    private final AuditService audit;
    private final FbnProperties props;

    public ShareholderController(ShareRegisterService register, OwnershipService ownership, ShareholderRepository shareholders,
                                 InvestmentRepository investments, ShareTransactionRepository shareTx, ShareholdingRepository holdings,
                                 ShareTransferRepository transfers, AgreementRepository agreements, ExitRequestRepository exits,
                                 ShareClassRepository classes, UserRepository users, UserRoleRepository userRoles,
                                 TransactionRepository transactions, CompanyRepository companies, FieldEncryptor encryptor,
                                 AuditService audit, FbnProperties props) {
        this.register = register;
        this.ownership = ownership;
        this.shareholders = shareholders;
        this.investments = investments;
        this.shareTx = shareTx;
        this.holdings = holdings;
        this.transfers = transfers;
        this.agreements = agreements;
        this.exits = exits;
        this.classes = classes;
        this.users = users;
        this.userRoles = userRoles;
        this.transactions = transactions;
        this.companies = companies;
        this.encryptor = encryptor;
        this.audit = audit;
        this.props = props;
    }

    /** Company-wide shareholder information is visible to shareholders, admins and accountants. */
    private AuthUser requireInternal() {
        AuthUser me = CurrentUser.get();
        if (!me.hasAny(RoleName.SHAREHOLDER, RoleName.ADMIN, RoleName.SUPER_ADMIN, RoleName.ACCOUNTANT)) {
            throw ApiException.forbidden("Shareholder information is restricted");
        }
        return me;
    }

    private String name(UUID shareholderId) {
        return shareholders.findById(shareholderId).flatMap(s -> users.findById(s.getUserId())).map(u -> u.getFullName()).orElse("—");
    }

    private String code(UUID shareholderId) {
        return shareholders.findById(shareholderId).map(Shareholder::getShareholderCode).orElse("—");
    }

    // ------------------------------------------------------------- company
    @GetMapping("/company")
    public CompanyView company() {
        Company c = companies.findById(props.companyId()).orElseThrow();
        return new CompanyView(c.getId(), c.getCompanyName(), c.getCin(), c.getPan(), c.getGstNumber(), c.getRegisteredAddress(),
                c.getIncorporationDate(), c.getAuthorizedCapital(), c.getStatus());
    }

    @PutMapping("/company")
    @PreAuthorize("hasRole('SUPER_ADMIN')")
    @Transactional
    public CompanyView updateCompany(@Valid @RequestBody CompanyUpdate r) {
        Company c = companies.findById(props.companyId()).orElseThrow();
        CompanyView before = company();
        c.setCompanyName(r.companyName());
        c.setCin(blankToNull(r.cin()));
        c.setPan(blankToNull(r.pan()));
        c.setGstNumber(blankToNull(r.gstNumber()));
        c.setRegisteredAddress(r.registeredAddress());
        c.setIncorporationDate(r.incorporationDate());
        c.setAuthorizedCapital(r.authorizedCapital());
        c.setStatus(r.status());
        companies.saveAndFlush(c);
        CompanyView after = company();
        audit.log("COMPANY_UPDATED", "Company", c.getId(), before, after);
        return after;
    }

    private static String blankToNull(String s) { return s == null || s.isBlank() ? null : s; }

    // ------------------------------------------------------------- shareholders
    @GetMapping("/shareholders")
    public List<ShareholderView> list() {
        AuthUser me = requireInternal();
        var cap = ownership.capTable(LocalDate.now(props.zone()));
        Map<UUID, OwnershipService.HolderPosition> pos = new HashMap<>();
        cap.holders().forEach(h -> pos.put(h.shareholderId(), h));
        return shareholders.findAllByOrderByShareholderCode().stream().map(s -> view(s, pos.get(s.getId()), me)).toList();
    }

    @GetMapping("/shareholders/me")
    @PreAuthorize("hasRole('SHAREHOLDER')")
    public ShareholderView me() {
        AuthUser me = CurrentUser.get();
        Shareholder s = shareholders.findByUserId(me.id()).orElseThrow(() -> ApiException.notFound("Shareholder profile"));
        return detail(s.getId());
    }

    @GetMapping("/shareholders/{id}")
    public ShareholderView detail(@PathVariable UUID id) {
        AuthUser me = requireInternal();
        Shareholder s = shareholders.findById(id).orElseThrow(() -> ApiException.notFound("Shareholder"));
        var pos = ownership.capTable(LocalDate.now(props.zone())).holders().stream().filter(h -> h.shareholderId().equals(id)).findFirst().orElse(null);
        return view(s, pos, me);
    }

    private ShareholderView view(Shareholder s, OwnershipService.HolderPosition p, AuthUser me) {
        var u = users.findById(s.getUserId()).orElseThrow();
        boolean self = me.id().equals(s.getUserId());
        boolean privileged = me.isFinance() || self;
        BigDecimal invested = investments.findByShareholderIdOrderByInvestmentDateDesc(s.getId()).stream()
                .filter(i -> !"REFUNDED".equals(i.getStatus()) && !i.getInvestmentType().equals("SHAREHOLDER_LOAN"))
                .map(Investment::getAmount).reduce(BigDecimal.ZERO, BigDecimal::add);
        String pan = null;
        if (privileged && s.getPanEncrypted() != null) pan = FieldEncryptor.mask(encryptor.decrypt(s.getPanEncrypted()));
        return new ShareholderView(s.getId(), s.getUserId(), s.getShareholderCode(), u.getFullName(),
                privileged ? u.getEmail() : null, privileged ? u.getPhone() : null, s.getShareholderType(), pan,
                privileged ? s.getAddress() : null, s.getJoinedAt(), s.getStatus(),
                p == null ? 0 : p.totalShares(), p == null ? BigDecimal.ZERO : p.ownershipPercent(),
                p == null ? BigDecimal.ZERO : p.votingPercent(), invested.setScale(2),
                userRoles.existsByUserIdAndRole_RoleName(s.getUserId(), RoleName.WORKER));
    }

    @PostMapping("/shareholders")
    @ResponseStatus(HttpStatus.CREATED)
    @PreAuthorize("hasAnyRole('SUPER_ADMIN','ADMIN')")
    public ShareholderView registerShareholder(@Valid @RequestBody RegisterShareholderRequest r) {
        Shareholder s = register.register(r);
        return view(s, null, CurrentUser.get());
    }

    // ------------------------------------------------------------- ownership
    @GetMapping("/ownership/cap-table")
    public OwnershipService.CapTable capTable(@RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate asOf) {
        requireInternal();
        return ownership.capTable(asOf == null ? LocalDate.now(props.zone()) : asOf);
    }

    @GetMapping("/ownership/history")
    public List<HoldingHistoryView> history(@RequestParam(required = false) UUID shareholderId) {
        requireInternal();
        var rows = shareholderId == null ? holdings.findAllByOrderByEffectiveFromDesc() : holdings.findByShareholderIdOrderByEffectiveFromDesc(shareholderId);
        return rows.stream().map(h -> new HoldingHistoryView(h.getShareholderId(), code(h.getShareholderId()), name(h.getShareholderId()),
                h.getNumberOfShares(), h.getEffectiveFrom(), h.getEffectiveTo(), h.getStatus(), h.getSourceShareTransactionId())).toList();
    }

    @GetMapping("/share-classes")
    public List<ShareClass> shareClasses() {
        requireInternal();
        return classes.findAll();
    }

    // ------------------------------------------------------------- investments
    @GetMapping("/investments")
    public List<InvestmentView> investments(@RequestParam(required = false) UUID shareholderId) {
        requireInternal();
        var list = shareholderId == null ? investments.findAllByOrderByInvestmentDateDesc() : investments.findByShareholderIdOrderByInvestmentDateDesc(shareholderId);
        return list.stream().map(this::investmentView).toList();
    }

    private InvestmentView investmentView(Investment i) {
        String txn = i.getTransactionId() == null ? null : transactions.findById(i.getTransactionId()).map(t -> t.getTransactionNumber()).orElse(null);
        return new InvestmentView(i.getId(), i.getShareholderId(), code(i.getShareholderId()), name(i.getShareholderId()),
                i.getInvestmentType(), i.getAmount(), i.getPaymentMethod(), i.getPaymentReference(), i.getInvestmentDate(),
                i.getStatus(), txn, i.getNotes());
    }

    @PostMapping("/investments")
    @ResponseStatus(HttpStatus.CREATED)
    @PreAuthorize("hasAnyRole('SUPER_ADMIN','ADMIN','ACCOUNTANT')")
    public InvestmentView recordInvestment(@Valid @RequestBody InvestmentRequest r) {
        return investmentView(register.recordInvestment(r));
    }

    // ------------------------------------------------------------- share transactions
    @GetMapping("/share-transactions")
    public List<ShareTransactionView> shareTransactions(@RequestParam(required = false) UUID shareholderId) {
        requireInternal();
        var list = shareholderId == null ? shareTx.findAllByOrderByCreatedAtDesc() : shareTx.findByShareholderIdOrderByCreatedAtDesc(shareholderId);
        return list.stream().map(this::txView).toList();
    }

    private ShareTransactionView txView(ShareTransaction t) {
        return new ShareTransactionView(t.getId(), t.getShareholderId(), code(t.getShareholderId()), name(t.getShareholderId()),
                t.getTransactionType(), t.getNumberOfShares(), t.getPricePerShare(), t.getAmount(), t.getEffectiveDate(), t.getStatus(),
                t.getCertificateNumber(), t.getDistinctiveFrom(), t.getDistinctiveTo(), t.getApprovalId(), t.getResolutionDocumentId(),
                t.getNotes(), t.getCreatedAt());
    }

    @PostMapping("/share-allotments")
    @ResponseStatus(HttpStatus.CREATED)
    @PreAuthorize("hasAnyRole('SUPER_ADMIN','ADMIN')")
    public ShareTransactionView requestAllotment(@Valid @RequestBody AllotmentRequest r) {
        return txView(register.requestAllotment(r));
    }

    @PostMapping("/share-allotments/{id}/record")
    @PreAuthorize("hasAnyRole('SUPER_ADMIN','ADMIN')")
    public ShareTransactionView recordAllotment(@PathVariable UUID id, @Valid @RequestBody RecordAllotmentRequest r) {
        return txView(register.recordAllotment(id, r));
    }

    // ------------------------------------------------------------- transfers
    @GetMapping("/share-transfers")
    public List<TransferView> transfers() {
        requireInternal();
        return transfers.findAllByOrderByCreatedAtDesc().stream().map(this::transferView).toList();
    }

    private TransferView transferView(ShareTransfer t) {
        return new TransferView(t.getId(), t.getFromShareholderId(), name(t.getFromShareholderId()), t.getToShareholderId(),
                name(t.getToShareholderId()), t.getNumberOfShares(), t.getConsiderationAmount(), t.getTransferDate(), t.getStatus(),
                t.getApprovalId(), t.getInstrumentDocumentId(), t.isStampDutyPaid(), t.getNotes(), t.getCreatedAt());
    }

    @PostMapping("/share-transfers")
    @ResponseStatus(HttpStatus.CREATED)
    @PreAuthorize("hasAnyRole('SUPER_ADMIN','ADMIN','SHAREHOLDER')")
    public TransferView requestTransfer(@Valid @RequestBody TransferRequest r) {
        return transferView(register.requestTransfer(r));
    }

    @PostMapping("/share-transfers/{id}/record")
    @PreAuthorize("hasAnyRole('SUPER_ADMIN','ADMIN')")
    public TransferView recordTransfer(@PathVariable UUID id, @Valid @RequestBody RecordTransferRequest r) {
        return transferView(register.recordTransfer(id, r));
    }

    // ------------------------------------------------------------- exit requests
    @GetMapping("/shareholder-exits")
    public List<ExitView> exits() {
        AuthUser me = requireInternal();
        var list = me.isFinance() ? exits.findAllByOrderByCreatedAtDesc()
                : shareholders.findByUserId(me.id()).map(s -> exits.findByShareholderIdOrderByCreatedAtDesc(s.getId())).orElse(List.of());
        return list.stream().map(e -> new ExitView(e.getId(), e.getShareholderId(), name(e.getShareholderId()), e.getReason(),
                e.getProposedExitRoute(), e.getStatus(), e.getResolutionNotes(), e.getCreatedAt())).toList();
    }

    @PostMapping("/shareholder-exits")
    @PreAuthorize("hasRole('SHAREHOLDER')")
    @Transactional
    public ExitView requestExit(@Valid @RequestBody ExitRequestBody r) {
        AuthUser me = CurrentUser.get();
        Shareholder s = shareholders.findByUserId(me.id()).orElseThrow(() -> ApiException.notFound("Shareholder profile"));
        if (!Set.of("TRANSFER_TO_EXISTING", "TRANSFER_TO_NEW", "BUYBACK", "OTHER").contains(r.proposedExitRoute())) throw ApiException.badRequest("Invalid exit route");
        ExitRequest e = new ExitRequest();
        e.setShareholderId(s.getId());
        e.setReason(r.reason());
        e.setProposedExitRoute(r.proposedExitRoute());
        e.setStatus("REQUESTED");
        exits.save(e);
        audit.log("EXIT_REQUESTED", "Shareholder", s.getId(), Map.of("route", r.proposedExitRoute()));
        return new ExitView(e.getId(), s.getId(), name(s.getId()), e.getReason(), e.getProposedExitRoute(), e.getStatus(), null, e.getCreatedAt());
    }

    @PutMapping("/shareholder-exits/{id}")
    @PreAuthorize("hasAnyRole('SUPER_ADMIN','ADMIN')")
    @Transactional
    public ExitView decideExit(@PathVariable UUID id, @Valid @RequestBody ExitDecision r) {
        ExitRequest e = exits.findById(id).orElseThrow(() -> ApiException.notFound("Exit request"));
        if (!Set.of("UNDER_REVIEW", "COMPLETED", "REJECTED").contains(r.status())) throw ApiException.badRequest("Invalid status");
        if ("COMPLETED".equals(r.status()) && ownership.capTable(LocalDate.now(props.zone())).holders().stream()
                .anyMatch(h -> h.shareholderId().equals(e.getShareholderId()) && h.totalShares() > 0)) {
            throw ApiException.rule("The shareholder still holds shares. Register the transfer/buy-back first.");
        }
        String before = e.getStatus();
        e.setStatus(r.status());
        e.setResolutionNotes(r.resolutionNotes());
        e.setReviewedBy(CurrentUser.get().id());
        if ("COMPLETED".equals(r.status())) shareholders.findById(e.getShareholderId()).ifPresent(s -> s.setStatus("EXITED"));
        audit.log("EXIT_DECIDED", "ExitRequest", id, Map.of("status", before), Map.of("status", r.status()));
        return new ExitView(e.getId(), e.getShareholderId(), name(e.getShareholderId()), e.getReason(), e.getProposedExitRoute(),
                e.getStatus(), e.getResolutionNotes(), e.getCreatedAt());
    }

    // ------------------------------------------------------------- agreements
    @GetMapping("/shareholder-agreements")
    public List<AgreementView> agreements() {
        requireInternal();
        return agreements.findAllByOrderByEffectiveDateDesc().stream().map(a -> new AgreementView(a.getId(), a.getAgreementName(),
                a.getVersionNumber(), a.getDocumentId(), a.getEffectiveDate(), a.getExpiryDate(), a.getApprovalStatus(), a.getCreatedAt())).toList();
    }

    @PostMapping("/shareholder-agreements")
    @PreAuthorize("hasAnyRole('SUPER_ADMIN','ADMIN')")
    @Transactional
    public AgreementView addAgreement(@Valid @RequestBody AgreementRequest r) {
        int version = agreements.findTopByAgreementNameOrderByVersionNumberDesc(r.agreementName()).map(a -> a.getVersionNumber() + 1).orElse(1);
        ShareholderAgreement a = new ShareholderAgreement();
        a.setAgreementName(r.agreementName());
        a.setVersionNumber(version);
        a.setDocumentId(r.documentId());
        a.setEffectiveDate(r.effectiveDate());
        a.setExpiryDate(r.expiryDate());
        a.setUploadedBy(CurrentUser.get().id());
        a.setApprovalStatus(r.approvalStatus() == null ? "DRAFT" : r.approvalStatus());
        agreements.save(a);
        audit.log("AGREEMENT_ADDED", "ShareholderAgreement", a.getId(), Map.of("name", r.agreementName(), "version", version));
        return new AgreementView(a.getId(), a.getAgreementName(), version, a.getDocumentId(), a.getEffectiveDate(), a.getExpiryDate(),
                a.getApprovalStatus(), Instant.now());
    }
}
