package com.fbn.media;

import com.fbn.common.BaseEntity;
import jakarta.persistence.Entity;
import jakarta.persistence.Table;
import lombok.Getter;
import lombok.Setter;
import org.hibernate.annotations.CreationTimestamp;

import java.time.Instant;
import java.util.UUID;

@Entity
@Table(name = "catalog_images")
@Getter
@Setter
public class CatalogImage extends BaseEntity {
    private String ownerType;
    private UUID ownerId;
    private String imageUrl;
    private String altText;
    private String credit;
    private String sourceUrl;
    private int sortOrder;
    @CreationTimestamp
    @jakarta.persistence.Column(updatable = false)
    private Instant createdAt;
}
