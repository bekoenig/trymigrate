-- V21: Zero-downtime foreign key: add as NOT VALID to avoid a long table scan
-- and blocking lock, then validate separately in the next migration.

ALTER TABLE order_items
    ADD CONSTRAINT fk_order_items_variant
    FOREIGN KEY (product_variant_id)
    REFERENCES product_variants (id)
    ON DELETE RESTRICT
    NOT VALID;
