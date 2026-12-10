package com.fbn.business;

import com.fbn.business.BusinessEntities.*;
import com.fbn.business.BusinessRepositories.*;
import com.fbn.common.ApiException;
import com.fbn.media.ImageService;
import com.fbn.security.AuthUser;
import com.fbn.security.CurrentUser;
import com.fbn.shareholder.ShareRepositories.ShareholderRepository;
import com.fbn.user.RoleName;
import jakarta.validation.Valid;
import org.springframework.http.HttpStatus;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.*;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.Map;
import java.util.UUID;

@RestController
@RequestMapping("/api")
public class BusinessController {
    private final BusinessService service;
    private final BusinessRepository businesses;
    private final ProposalRepository proposals;
    private final CategoryRepository categories;
    private final DiscussionRepository discussions;
    private final CommentRepository comments;
    private final ShareholderRepository shareholders;
    private final ImageService images;

    public BusinessController(BusinessService service, BusinessRepository businesses, ProposalRepository proposals,
                              CategoryRepository categories, DiscussionRepository discussions, CommentRepository comments,
                              ShareholderRepository shareholders, ImageService images) {
        this.service = service;
        this.businesses = businesses;
        this.proposals = proposals;
        this.categories = categories;
        this.discussions = discussions;
        this.comments = comments;
        this.shareholders = shareholders;
        this.images = images;
    }

    public record BusinessView(UUID id, String businessName, String businessCategory, String description, LocalDate startDate,
                               BigDecimal initialBudget, String status, String imageUrl, UUID proposalId,
                               List<ImageService.ImageView> images) {}

    public record ProposalView(UUID id, String businessName, String businessCategory, String description, BigDecimal estimatedInvestment,
                               BigDecimal expectedRevenue, BigDecimal expectedExpenses, BigDecimal expectedMonthlyProfit,
                               String status, UUID approvalId, UUID approvedBusinessId, String proposedByName, Instant createdAt) {}

    public record CommentView(UUID id, String author, String comment, Instant createdAt) {}

    private BusinessView view(Business b) {
        return new BusinessView(b.getId(), b.getBusinessName(), b.getBusinessCategory(), b.getDescription(), b.getStartDate(),
                b.getInitialBudget(), b.getStatus(), b.getImageUrl(), b.getProposalId(), images.list(ImageService.BUSINESS, b.getId()));
    }

    private ProposalView view(BusinessProposal p) {
        String by = shareholders.findById(p.getProposedBy()).map(s -> service.userName(s.getUserId())).orElse("—");
        return new ProposalView(p.getId(), p.getBusinessName(), p.getBusinessCategory(), p.getDescription(), p.getEstimatedInvestment(),
                p.getExpectedRevenue(), p.getExpectedExpenses(), p.getExpectedRevenue().subtract(p.getExpectedExpenses()), p.getStatus(),
                p.getApprovalId(), p.getApprovedBusinessId(), by, p.getCreatedAt());
    }

    private void requireGovernance() {
        AuthUser me = CurrentUser.get();
        if (!me.hasAny(RoleName.SHAREHOLDER, RoleName.ADMIN, RoleName.SUPER_ADMIN, RoleName.ACCOUNTANT)) throw ApiException.forbidden("Not permitted");
    }

    // Public catalogue (no login): active businesses only, no financial data
    @GetMapping("/public/businesses")
    public List<BusinessView> publicBusinesses() {
        return businesses.findByStatusOrderByBusinessName("ACTIVE").stream()
                .map(b -> new BusinessView(b.getId(), b.getBusinessName(), b.getBusinessCategory(), b.getDescription(), null, null,
                        b.getStatus(), b.getImageUrl(), null, images.list(ImageService.BUSINESS, b.getId()))).toList();
    }

    @GetMapping("/businesses")
    public List<BusinessView> list() {
        AuthUser me = CurrentUser.get();
        if (me.hasAny(RoleName.SHAREHOLDER, RoleName.ADMIN, RoleName.SUPER_ADMIN, RoleName.ACCOUNTANT, RoleName.WORKER)) {
            return businesses.findAllByOrderByBusinessName().stream().map(this::view).toList();
        }
        return publicBusinesses();
    }

    // Image gallery (external https links with alt text + credit). First image also becomes the cover imageUrl.
    @PutMapping("/businesses/{id}/images")
    @PreAuthorize("hasAnyRole('SUPER_ADMIN','ADMIN')")
    public BusinessView updateImages(@PathVariable UUID id, @Valid @RequestBody ImageService.ImagesRequest input) {
        Business b = businesses.findById(id).orElseThrow(() -> ApiException.notFound("Business"));
        var saved = images.replace(ImageService.BUSINESS, id, input.images());
        b.setImageUrl(saved.isEmpty() ? null : saved.get(0).url().length() <= 500 ? saved.get(0).url() : null);
        businesses.save(b);
        return view(b);
    }

    @GetMapping("/businesses/{id}")
    public BusinessView get(@PathVariable UUID id) {
        return view(businesses.findById(id).orElseThrow(() -> ApiException.notFound("Business")));
    }

    @PutMapping("/businesses/{id}")
    @PreAuthorize("hasAnyRole('SUPER_ADMIN','ADMIN')")
    public BusinessView update(@PathVariable UUID id, @Valid @RequestBody BusinessService.BusinessUpdate r) {
        return view(service.update(id, r));
    }

    @GetMapping("/business-categories")
    public List<BusinessCategory> categories() { return categories.findAllByOrderByName(); }

    public record CategoryRequest(String name, String description) {}

    @PostMapping("/business-categories")
    @PreAuthorize("hasAnyRole('SUPER_ADMIN','ADMIN')")
    @ResponseStatus(HttpStatus.CREATED)
    public BusinessCategory addCategory(@RequestBody CategoryRequest r) { return service.addCategory(r.name(), r.description()); }

    // Proposals
    @GetMapping("/business-proposals")
    public List<ProposalView> proposals(@RequestParam(required = false) String status) {
        requireGovernance();
        var list = status == null ? proposals.findAllByOrderByCreatedAtDesc() : proposals.findByStatusOrderByCreatedAtDesc(status);
        return list.stream().map(this::view).toList();
    }

    @GetMapping("/business-proposals/{id}")
    public ProposalView proposal(@PathVariable UUID id) {
        requireGovernance();
        return view(proposals.findById(id).orElseThrow(() -> ApiException.notFound("Proposal")));
    }

    @PostMapping("/business-proposals")
    @ResponseStatus(HttpStatus.CREATED)
    @PreAuthorize("hasRole('SHAREHOLDER')")
    public ProposalView propose(@Valid @RequestBody BusinessService.ProposalRequest r) { return view(service.propose(r)); }

    @PostMapping("/business-proposals/{id}/withdraw")
    public ProposalView withdraw(@PathVariable UUID id) { return view(service.withdraw(id)); }

    @PostMapping("/business-proposals/{id}/establish")
    @PreAuthorize("hasAnyRole('SUPER_ADMIN','ADMIN')")
    public BusinessView establish(@PathVariable UUID id, @Valid @RequestBody BusinessService.EstablishRequest r) {
        return view(service.establish(id, r));
    }

    @GetMapping("/business-proposals/{id}/comments")
    public List<CommentView> comments(@PathVariable UUID id) {
        requireGovernance();
        return discussions.findByProposalIdOrderByCreatedAt(id).stream()
                .flatMap(d -> comments.findByDiscussionIdOrderByCreatedAt(d.getId()).stream())
                .map(c -> new CommentView(c.getId(), service.userName(c.getUserId()), c.getComment(), c.getCreatedAt())).toList();
    }

    @PostMapping("/business-proposals/{id}/comments")
    @ResponseStatus(HttpStatus.CREATED)
    public CommentView addComment(@PathVariable UUID id, @RequestBody Map<String, String> body) {
        var c = service.comment(id, body.get("comment"));
        return new CommentView(c.getId(), service.userName(c.getUserId()), c.getComment(), c.getCreatedAt());
    }
}
