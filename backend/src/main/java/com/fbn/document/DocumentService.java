package com.fbn.document;

import com.fbn.audit.AuditService;
import com.fbn.blockchain.BlockchainOutboxService;
import com.fbn.common.ApiException;
import com.fbn.common.Hashing;
import com.fbn.common.PageResponse;
import com.fbn.common.Pages;
import com.fbn.security.AuthUser;
import com.fbn.security.CurrentUser;
import com.fbn.user.RoleName;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.multipart.MultipartFile;

import java.io.IOException;
import java.io.InputStream;
import java.time.Instant;
import java.time.LocalDate;
import java.util.*;

/**
 * Secure document vault. Stores file bytes in object storage, metadata + SHA-256 in PostgreSQL, and records the
 * hash of legal documents on the blockchain outbox. Uploading a document does NOT make it legally valid; documents
 * remain UNVERIFIED until an authorised person reviews them.
 */
@Service
public class DocumentService {
    private static final Map<String, String> ALLOWED = Map.of(
            "application/pdf", "pdf", "image/png", "png", "image/jpeg", "jpg", "image/webp", "webp",
            "text/csv", "csv", "text/plain", "txt",
            "application/vnd.openxmlformats-officedocument.wordprocessingml.document", "docx",
            "application/vnd.openxmlformats-officedocument.spreadsheetml.sheet", "xlsx");
    private static final Set<String> LEGAL_TYPES = Set.of("CERTIFICATE_OF_INCORPORATION", "MEMORANDUM_OF_ASSOCIATION",
            "ARTICLES_OF_ASSOCIATION", "SHAREHOLDER_AGREEMENT", "SHARE_CERTIFICATE", "SHARE_ALLOTMENT_RECORD",
            "SHARE_TRANSFER_RECORD", "BOARD_RESOLUTION", "SHAREHOLDER_RESOLUTION", "ASSET_PURCHASE_INVOICE", "FINANCIAL_REPORT");
    private static final long MAX_BYTES = 20L * 1024 * 1024;

    private final DocumentRepository repo;
    private final StorageProvider storage;
    private final AuditService audit;
    private final BlockchainOutboxService outbox;

    public DocumentService(DocumentRepository repo, StorageProvider storage, AuditService audit, BlockchainOutboxService outbox) {
        this.repo = repo;
        this.storage = storage;
        this.audit = audit;
        this.outbox = outbox;
    }

    public record UploadMeta(String documentType, String documentName, String referenceType, UUID referenceId,
                             String accessLevel, LocalDate issueDate, LocalDate expiryDate, UUID replacesGroupId) {}

    public record DocumentDto(UUID id, UUID groupId, int version, boolean latest, String documentType, String documentName,
                              String contentType, long sizeBytes, String sha256, String referenceType, UUID referenceId,
                              String accessLevel, LocalDate issueDate, LocalDate expiryDate, String verificationStatus,
                              String verificationNotes, String signatureStatus, UUID uploadedBy, Instant uploadedAt) {}

    public static DocumentDto toDto(Document d) {
        return new DocumentDto(d.getId(), d.getDocumentGroupId(), d.getVersionNumber(), d.isLatest(), d.getDocumentType(),
                d.getDocumentName(), d.getContentType(), d.getSizeBytes(), d.getSha256(), d.getReferenceType(), d.getReferenceId(),
                d.getAccessLevel(), d.getIssueDate(), d.getExpiryDate(), d.getVerificationStatus(), d.getVerificationNotes(),
                d.getSignatureStatus(), d.getUploadedBy(), d.getUploadedAt());
    }

    @Transactional
    public DocumentDto upload(MultipartFile file, UploadMeta meta) {
        if (file == null || file.isEmpty()) throw ApiException.badRequest("Please choose a file to upload");
        try {
            return toDto(store(file.getBytes(), file.getContentType(), meta));
        } catch (IOException e) {
            throw ApiException.badRequest("Could not read uploaded file");
        }
    }

    @Transactional
    public Document store(byte[] bytes, String contentType, UploadMeta meta) {
        return storeAs(CurrentUser.get(), bytes, contentType, meta);
    }

    /** Stores a document on behalf of a given actor (used by scheduled jobs running as the system user). */
    @Transactional
    public Document storeAs(AuthUser me, byte[] bytes, String contentType, UploadMeta meta) {
        if (bytes.length == 0 || bytes.length > MAX_BYTES) throw ApiException.badRequest("File must be between 1 byte and 20 MB");
        String ext = ALLOWED.get(contentType);
        if (ext == null) throw ApiException.badRequest("File type not allowed. Use PDF, PNG, JPG, WEBP, DOCX, XLSX, CSV or TXT.");
        if (!magicMatches(bytes, ext)) throw ApiException.badRequest("File content does not match its declared type");
        String access = meta.accessLevel() == null ? "ADMINS" : meta.accessLevel();
        if (!Set.of("ALL_INTERNAL", "SHAREHOLDERS", "ADMINS", "OWNER_ONLY").contains(access)) throw ApiException.badRequest("Invalid access level");
        if (meta.expiryDate() != null && meta.issueDate() != null && meta.expiryDate().isBefore(meta.issueDate())) {
            throw ApiException.badRequest("Expiry date cannot be before issue date");
        }
        Document d = new Document();
        if (meta.replacesGroupId() != null) {
            Document prev = repo.findTopByDocumentGroupIdOrderByVersionNumberDesc(meta.replacesGroupId())
                    .orElseThrow(() -> ApiException.notFound("Document to replace"));
            assertCanManage(prev, me);
            prev.setLatest(false);
            repo.saveAndFlush(prev);
            d.setDocumentGroupId(prev.getDocumentGroupId());
            d.setVersionNumber(prev.getVersionNumber() + 1);
            d.setDocumentType(prev.getDocumentType());
            d.setReferenceType(prev.getReferenceType());
            d.setReferenceId(prev.getReferenceId());
        } else {
            d.setDocumentGroupId(UUID.randomUUID());
            d.setVersionNumber(1);
            d.setDocumentType(meta.documentType());
            d.setReferenceType(meta.referenceType());
            d.setReferenceId(meta.referenceId());
        }
        if (d.getDocumentType() == null) throw ApiException.badRequest("Document type is required");
        String name = sanitize(meta.documentName() == null ? "document." + ext : meta.documentName());
        d.setDocumentName(name);
        d.setUploadedBy(me.id());
        d.setOwnerUserId(me.id());
        d.setContentType(contentType);
        d.setSizeBytes(bytes.length);
        d.setSha256(Hashing.sha256(bytes));
        d.setAccessLevel(access);
        d.setIssueDate(meta.issueDate());
        d.setExpiryDate(meta.expiryDate());
        d.setFileKey(d.getDocumentGroupId() + "/v" + d.getVersionNumber() + "-" + UUID.randomUUID() + "." + ext);
        storage.put(d.getFileKey(), bytes, contentType);
        repo.save(d);
        audit.log("DOCUMENT_UPLOADED", "Document", d.getId(), Map.of("type", d.getDocumentType(), "name", name,
                "version", d.getVersionNumber(), "sha256", d.getSha256()));
        if (LEGAL_TYPES.contains(d.getDocumentType())) {
            outbox.record("DOCUMENT_HASH", "Document", d.getId(), Map.of("documentType", d.getDocumentType(),
                    "sha256", d.getSha256(), "version", d.getVersionNumber(), "groupId", d.getDocumentGroupId().toString()));
        }
        return d;
    }

    public Document get(UUID id) {
        return repo.findById(id).orElseThrow(() -> ApiException.notFound("Document"));
    }

    public Document getReadable(UUID id) {
        Document d = get(id);
        if (!canRead(d, CurrentUser.get())) throw ApiException.forbidden("You are not allowed to access this document");
        return d;
    }

    public InputStream open(Document d) { return storage.get(d.getFileKey()); }

    @Transactional
    public void recordDownload(Document d) {
        audit.log("DOCUMENT_DOWNLOADED", "Document", d.getId(), Map.of("name", d.getDocumentName()));
    }

    @Transactional
    public DocumentDto verify(UUID id, boolean verified, String notes) {
        AuthUser me = CurrentUser.get();
        if (!me.isFinance()) throw ApiException.forbidden("Only administrators or accountants can verify documents");
        Document d = get(id);
        if (d.getUploadedBy().equals(me.id()) && !me.has(RoleName.SUPER_ADMIN)) {
            throw ApiException.rule("A document must be verified by someone other than the uploader");
        }
        d.setVerificationStatus(verified ? "VERIFIED" : "REJECTED");
        d.setVerifiedBy(me.id());
        d.setVerifiedAt(Instant.now());
        d.setVerificationNotes(notes);
        audit.log("DOCUMENT_VERIFICATION", "Document", id, Map.of("status", d.getVerificationStatus(), "notes", String.valueOf(notes)));
        return toDto(d);
    }

    @Transactional
    public DocumentDto requestSignature(UUID id, String reference) {
        Document d = get(id);
        assertCanManage(d, CurrentUser.get());
        d.setSignatureStatus(reference == null ? "SIGNATURE_REQUESTED" : "SIGNED_EXTERNALLY");
        d.setSignatureReference(reference);
        audit.log("DOCUMENT_SIGNATURE_STATUS", "Document", id, Map.of("status", d.getSignatureStatus()));
        return toDto(d);
    }

    @Transactional(readOnly = true)
    public PageResponse<DocumentDto> search(String type, String referenceType, UUID referenceId, String q, int page, int size) {
        AuthUser me = CurrentUser.get();
        var p = Pages.of(page, size, null, Set.of("uploadedAt", "documentName", "expiryDate"), "uploadedAt");
        return PageResponse.of(repo.search(type, referenceType, referenceId, q == null || q.isBlank() ? null : q,
                readableLevels(me), me.id(), me.isAdmin(), p), DocumentService::toDto);
    }

    public List<DocumentDto> versions(UUID groupId) {
        AuthUser me = CurrentUser.get();
        List<Document> all = repo.findByDocumentGroupIdOrderByVersionNumberDesc(groupId);
        if (all.isEmpty() || !canRead(all.get(0), me)) throw ApiException.notFound("Document");
        return all.stream().map(DocumentService::toDto).toList();
    }

    public boolean canRead(Document d, AuthUser u) {
        if (u.isAdmin()) return true;
        if (u.id().equals(d.getOwnerUserId())) return true;
        return switch (d.getAccessLevel()) {
            case "ALL_INTERNAL" -> u.hasAny(RoleName.SHAREHOLDER, RoleName.WORKER, RoleName.ACCOUNTANT);
            case "SHAREHOLDERS" -> u.hasAny(RoleName.SHAREHOLDER, RoleName.ACCOUNTANT);
            case "ADMINS" -> u.has(RoleName.ACCOUNTANT);
            default -> false;
        };
    }

    private List<String> readableLevels(AuthUser u) {
        if (u.isAdmin()) return List.of("ALL_INTERNAL", "SHAREHOLDERS", "ADMINS", "OWNER_ONLY");
        List<String> l = new ArrayList<>(List.of("OWNER_ONLY"));
        if (u.hasAny(RoleName.SHAREHOLDER, RoleName.WORKER, RoleName.ACCOUNTANT)) l.add("ALL_INTERNAL");
        if (u.hasAny(RoleName.SHAREHOLDER, RoleName.ACCOUNTANT)) l.add("SHAREHOLDERS");
        if (u.has(RoleName.ACCOUNTANT)) l.add("ADMINS");
        return l;
    }

    private void assertCanManage(Document d, AuthUser u) {
        if (!u.isFinance() && !u.id().equals(d.getUploadedBy())) throw ApiException.forbidden("Not permitted to manage this document");
    }

    static String sanitize(String name) {
        String n = name.replaceAll("[\\\\/:*?\"<>|\\r\\n]", "_").trim();
        if (n.length() > 200) n = n.substring(0, 200);
        return n.isEmpty() ? "document" : n;
    }

    static boolean magicMatches(byte[] b, String ext) {
        return switch (ext) {
            case "pdf" -> startsWith(b, new byte[]{'%', 'P', 'D', 'F'});
            case "png" -> startsWith(b, new byte[]{(byte) 0x89, 'P', 'N', 'G'});
            case "jpg" -> startsWith(b, new byte[]{(byte) 0xFF, (byte) 0xD8, (byte) 0xFF});
            case "webp" -> b.length > 12 && b[8] == 'W' && b[9] == 'E' && b[10] == 'B' && b[11] == 'P';
            case "docx", "xlsx" -> startsWith(b, new byte[]{'P', 'K', 3, 4});
            default -> true; // csv / txt: plain text
        };
    }

    private static boolean startsWith(byte[] b, byte[] prefix) {
        if (b.length < prefix.length) return false;
        for (int i = 0; i < prefix.length; i++) if (b[i] != prefix[i]) return false;
        return true;
    }
}
