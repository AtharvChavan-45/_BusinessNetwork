package com.fbn.seed;

import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fbn.business.BusinessRepositories.BusinessRepository;
import com.fbn.catalog.CatalogRepositories.ServiceRepository;
import com.fbn.config.FbnProperties;
import com.fbn.media.ImageService;
import com.fbn.security.SystemActor;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.context.event.ApplicationReadyEvent;
import org.springframework.context.event.EventListener;
import org.springframework.core.annotation.Order;
import org.springframework.core.io.ClassPathResource;
import org.springframework.stereotype.Component;

import java.io.InputStream;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * Attaches curated, openly licensed photos (Wikimedia Commons, CC / public domain, credited) to the
 * FICTIONAL demo services and businesses. Runs after {@link DemoDataSeeder}, only when demo seeding is
 * enabled, only for rows whose name ends in "(Demo)" and that have no gallery yet — so it never touches
 * real records or galleries an admin has edited.
 */
@Component
public class DemoImages {
    private static final Logger log = LoggerFactory.getLogger(DemoImages.class);

    record Img(String url, String alt, String credit, String sourceUrl) {}
    record Data(Map<String, List<Img>> services, Map<String, List<Img>> businesses) {}

    private final FbnProperties props;
    private final ServiceRepository services;
    private final BusinessRepository businesses;
    private final ImageService images;
    private final ObjectMapper mapper;

    public DemoImages(FbnProperties props, ServiceRepository services, BusinessRepository businesses, ImageService images, ObjectMapper mapper) {
        this.props = props;
        this.services = services;
        this.businesses = businesses;
        this.images = images;
        this.mapper = mapper;
    }

    @EventListener(ApplicationReadyEvent.class)
    @Order(200)
    public void onReady() {
        if (!props.seedDemoData()) return;
        Data data;
        try (InputStream in = new ClassPathResource("seed/demo-images.json").getInputStream()) {
            data = mapper.readValue(in, new TypeReference<Data>() {});
        } catch (Exception e) {
            log.warn("Demo image list could not be read; skipping demo photos", e);
            return;
        }
        int[] added = {0};
        SystemActor.run(() -> {
            for (var s : services.findAll()) {
                if (attach(ImageService.SERVICE, s.getId(), s.getServiceName(), data.services())) added[0]++;
            }
            for (var b : businesses.findAll()) {
                if (attach(ImageService.BUSINESS, b.getId(), b.getBusinessName(), data.businesses())) {
                    added[0]++;
                    if (b.getImageUrl() == null) {
                        b.setImageUrl(data.businesses().get(b.getBusinessName()).get(0).url());
                        businesses.save(b);
                    }
                }
            }
            return null;
        });
        if (added[0] > 0) log.info("Attached demo photos to {} demo services/businesses", added[0]);
    }

    private boolean attach(String type, UUID id, String name, Map<String, List<Img>> byName) {
        if (name == null || !name.endsWith("(Demo)")) return false;
        List<Img> list = byName == null ? null : byName.get(name);
        if (list == null || list.isEmpty() || images.has(type, id)) return false;
        images.replace(type, id, list.stream()
                .map(i -> new ImageService.ImageInput(i.url(), i.alt(), i.credit(), i.sourceUrl())).toList());
        return true;
    }
}
