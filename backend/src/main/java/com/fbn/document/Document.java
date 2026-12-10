package com.fbn.document;

import com.fbn.common.BaseEntity;
import jakarta.persistence.Entity;
import jakarta.persistence.Table;
import lombok.Getter;
import lombok.Setter;
import org.hibernate.annotations.CreationTimestamp;

import java.time.Instant;
import java.time.LocalDate;
import java.util.UUID;

@Entity
@Table(name = "documents")
@Getter
@Setter
public class Document extends BaseEntity {
    private UUID documentGroupId;
    private int versionNumber;
    private boolean isLatest = true;
    private UUID uploadedBy;
    private String documentType;
    private String documentName;
    private String fileKey;
    private String contentType;
    private long sizeBytes;
    private String sha256;
    private String referenceType;
    private UUID referenceId;
    private String accessLevel;
    private UUID ownerUserId;
    private LocalDate issueDate;
    private LocalDate expiryDate;
    private String verificationStatus = "UNVERIFIED";
    private UUID verifiedBy;
    private Instant verifiedAt;
    private String verificationNotes;
    private String signatureStatus = "NOT_SIGNED";
    private String signatureReference;
    @CreationTimestamp
    @jakarta.persistence.Column(updatable = false)
    private Instant uploadedAt;
}
