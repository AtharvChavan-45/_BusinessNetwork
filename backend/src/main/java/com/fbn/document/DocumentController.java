package com.fbn.document;

import com.fbn.common.PageResponse;
import org.springframework.core.io.InputStreamResource;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.http.ContentDisposition;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.multipart.MultipartFile;

import java.nio.charset.StandardCharsets;
import java.time.LocalDate;
import java.util.List;
import java.util.UUID;

@RestController
@RequestMapping("/api/documents")
public class DocumentController {
    private final DocumentService service;

    public DocumentController(DocumentService service) { this.service = service; }

    @PostMapping(consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    public DocumentService.DocumentDto upload(@RequestPart("file") MultipartFile file,
                                              @RequestParam(required = false) String documentType,
                                              @RequestParam(required = false) String documentName,
                                              @RequestParam(required = false) String referenceType,
                                              @RequestParam(required = false) UUID referenceId,
                                              @RequestParam(required = false) String accessLevel,
                                              @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate issueDate,
                                              @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate expiryDate,
                                              @RequestParam(required = false) UUID replacesGroupId) {
        String name = documentName != null && !documentName.isBlank() ? documentName : file.getOriginalFilename();
        return service.upload(file, new DocumentService.UploadMeta(documentType, name, referenceType, referenceId,
                accessLevel, issueDate, expiryDate, replacesGroupId));
    }

    @GetMapping
    public PageResponse<DocumentService.DocumentDto> list(@RequestParam(required = false) String type,
                                                          @RequestParam(required = false) String referenceType,
                                                          @RequestParam(required = false) UUID referenceId,
                                                          @RequestParam(required = false) String q,
                                                          @RequestParam(defaultValue = "0") int page,
                                                          @RequestParam(defaultValue = "20") int size) {
        return service.search(type, referenceType, referenceId, q, page, size);
    }

    @GetMapping("/{id}")
    public DocumentService.DocumentDto get(@PathVariable UUID id) {
        return DocumentService.toDto(service.getReadable(id));
    }

    @GetMapping("/groups/{groupId}/versions")
    public List<DocumentService.DocumentDto> versions(@PathVariable UUID groupId) { return service.versions(groupId); }

    @GetMapping("/{id}/download")
    public ResponseEntity<InputStreamResource> download(@PathVariable UUID id) {
        Document d = service.getReadable(id);
        service.recordDownload(d);
        return ResponseEntity.ok()
                .header(HttpHeaders.CONTENT_DISPOSITION, ContentDisposition.attachment().filename(d.getDocumentName(), StandardCharsets.UTF_8).build().toString())
                .header("X-Content-Type-Options", "nosniff")
                .contentType(MediaType.parseMediaType(d.getContentType()))
                .contentLength(d.getSizeBytes())
                .body(new InputStreamResource(service.open(d)));
    }

    public record VerifyRequest(boolean verified, String notes) {}

    @PostMapping("/{id}/verify")
    public DocumentService.DocumentDto verify(@PathVariable UUID id, @RequestBody VerifyRequest r) {
        return service.verify(id, r.verified(), r.notes());
    }

    public record SignatureRequest(String signatureReference) {}

    @PostMapping("/{id}/signature")
    public DocumentService.DocumentDto signature(@PathVariable UUID id, @RequestBody SignatureRequest r) {
        return service.requestSignature(id, r.signatureReference());
    }
}
