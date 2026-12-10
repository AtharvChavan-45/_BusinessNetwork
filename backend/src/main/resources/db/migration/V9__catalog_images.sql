-- Image galleries for services and businesses (shown on the public catalogue, landing page and mobile app).
-- Only HTTPS URLs are accepted; images are referenced, not stored, so attribution (credit + source) travels with them.
CREATE TABLE catalog_images (
    id          UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    owner_type  VARCHAR(20)   NOT NULL CHECK (owner_type IN ('SERVICE', 'BUSINESS')),
    owner_id    UUID          NOT NULL,
    image_url   VARCHAR(1000) NOT NULL CHECK (image_url ~ '^https://[^[:space:]]+$'),
    alt_text    VARCHAR(300)  NOT NULL,
    credit      VARCHAR(500),
    source_url  VARCHAR(1000) CHECK (source_url IS NULL OR source_url ~ '^https://[^[:space:]]+$'),
    sort_order  INT           NOT NULL DEFAULT 0,
    created_at  TIMESTAMPTZ   NOT NULL DEFAULT now()
);
CREATE INDEX idx_catalog_images_owner ON catalog_images (owner_type, owner_id, sort_order);
