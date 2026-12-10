package com.fbn.media;

import com.fbn.audit.AuditService;
import com.fbn.common.ApiException;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.net.URI;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

/** Image galleries for services and businesses. Images are external HTTPS links with alt text and attribution. */
@Service
public class ImageService {
    public static final String SERVICE = "SERVICE";
    public static final String BUSINESS = "BUSINESS";
    public static final int MAX_IMAGES = 8;

    public record ImageView(String url, String alt, String credit, String sourceUrl) {}

    public record ImageInput(@NotBlank @Size(max = 1000) String url, @NotBlank @Size(max = 300) String alt,
                             @Size(max = 500) String credit, @Size(max = 1000) String sourceUrl) {}

    /** Request body for PUT .../images: {"images":[{url, alt, credit, sourceUrl}, ...]} */
    public record ImagesRequest(@jakarta.validation.constraints.NotNull @Size(max = MAX_IMAGES) List<@jakarta.validation.Valid ImageInput> images) {}

    private final CatalogImageRepository images;
    private final AuditService audit;

    public ImageService(CatalogImageRepository images, AuditService audit) {
        this.images = images;
        this.audit = audit;
    }

    @Transactional(readOnly = true)
    public List<ImageView> list(String ownerType, UUID ownerId) {
        return images.findByOwnerTypeAndOwnerIdOrderBySortOrder(ownerType, ownerId).stream()
                .map(i -> new ImageView(i.getImageUrl(), i.getAltText(), i.getCredit(), i.getSourceUrl())).toList();
    }

    public boolean has(String ownerType, UUID ownerId) {
        return images.existsByOwnerTypeAndOwnerId(ownerType, ownerId);
    }

    /** Replaces the whole gallery (order = list order). */
    @Transactional
    public List<ImageView> replace(String ownerType, UUID ownerId, List<ImageInput> input) {
        if (input == null) input = List.of();
        if (input.size() > MAX_IMAGES) throw ApiException.badRequest("At most " + MAX_IMAGES + " images");
        for (ImageInput in : input) {
            requireHttps(in.url(), "Image URL");
            if (in.sourceUrl() != null && !in.sourceUrl().isBlank()) requireHttps(in.sourceUrl(), "Source URL");
        }
        var before = list(ownerType, ownerId);
        images.deleteByOwner(ownerType, ownerId);
        List<CatalogImage> saved = new ArrayList<>();
        int order = 0;
        for (ImageInput in : input) {
            CatalogImage i = new CatalogImage();
            i.setOwnerType(ownerType);
            i.setOwnerId(ownerId);
            i.setImageUrl(in.url().trim());
            i.setAltText(in.alt().trim());
            i.setCredit(blankToNull(in.credit()));
            i.setSourceUrl(blankToNull(in.sourceUrl()));
            i.setSortOrder(order++);
            saved.add(i);
        }
        images.saveAll(saved);
        var after = list(ownerType, ownerId);
        audit.log("IMAGES_UPDATED", ownerType, ownerId, before, after);
        return after;
    }

    static void requireHttps(String url, String what) {
        try {
            URI u = URI.create(url.trim());
            if (!"https".equalsIgnoreCase(u.getScheme()) || u.getHost() == null || u.getHost().isBlank()) throw new IllegalArgumentException();
        } catch (IllegalArgumentException e) {
            throw ApiException.badRequest(what + " must be a valid https:// link");
        }
    }

    private static String blankToNull(String s) {
        return s == null || s.isBlank() ? null : s.trim();
    }
}
