-- V42: Read models (views) and schema documentation.

CREATE OR REPLACE VIEW v_current_product_prices AS
SELECT
    p.id AS product_id,
    p.sku AS product_sku,
    p.name AS product_name,
    pv.id AS variant_id,
    pv.sku AS variant_sku,
    pp.amount,
    pp.currency,
    pp.valid_period
FROM product_prices pp
JOIN product_variants pv ON pv.id = pp.variant_id
JOIN products p ON p.id = pv.product_id
WHERE pp.valid_period @> current_date;

CREATE OR REPLACE VIEW v_category_tree AS
WITH RECURSIVE tree AS (
    SELECT id, parent_id, name, slug, 0 AS depth, name::text AS path
    FROM categories
    WHERE parent_id IS NULL
    UNION ALL
    SELECT c.id, c.parent_id, c.name, c.slug, tree.depth + 1, tree.path || ' / ' || c.name
    FROM categories c
    JOIN tree ON c.parent_id = tree.id
)
SELECT id, parent_id, name, slug, depth, path
FROM tree;

CREATE OR REPLACE VIEW v_order_overview AS
SELECT
    o.id,
    o.order_number,
    o.status::text AS status,
    c.email AS customer_email,
    o.currency,
    o.subtotal,
    o.tax,
    o.total_amount,
    (SELECT count(*) FROM order_items oi WHERE oi.order_id = o.id) AS item_count,
    (SELECT count(*) FROM order_status_history h WHERE h.order_id = o.id) AS status_changes
FROM orders o
JOIN customers c ON c.id = o.customer_id;

COMMENT ON TABLE customers IS 'Customer master data; soft-deletable and optimistically locked.';
COMMENT ON TABLE customer_addresses IS 'Customer addresses (1:N), one default per type.';
COMMENT ON TABLE customer_contacts IS 'Normalized contact points (1:N), one primary per type.';
COMMENT ON TABLE customer_profiles IS 'Optional 1:1 extension of customers with JSONB preferences.';
COMMENT ON TABLE categories IS 'Self-referencing category hierarchy.';
COMMENT ON TABLE products IS 'Product master data; prices live in product_prices.';
COMMENT ON TABLE product_variants IS 'Sellable variants of a product, one default per product.';
COMMENT ON TABLE product_prices IS 'Temporal prices per variant, non-overlapping via exclusion constraint.';
COMMENT ON TABLE tags IS 'Reusable product tag dictionary.';
COMMENT ON TABLE product_tags IS 'Many-to-many association between products and tags.';
COMMENT ON TABLE warehouses IS 'Physical stock locations.';
COMMENT ON TABLE stock_items IS 'Stock per warehouse and variant (composite primary key).';
COMMENT ON TABLE suppliers IS 'Suppliers for purchase orders.';
COMMENT ON TABLE purchase_orders IS 'Purchase orders sent to suppliers.';
COMMENT ON TABLE purchase_order_lines IS 'Lines of a purchase order with generated totals.';
COMMENT ON TABLE orders IS 'Customer orders with enum status and generated total.';
COMMENT ON TABLE order_items IS 'Order lines referencing variants, with generated line totals.';
COMMENT ON TABLE order_status_history IS 'Status transition history, maintained by trigger.';
COMMENT ON TABLE payments IS 'Payments with idempotency keys for safe retries.';
COMMENT ON TABLE reviews IS 'Customer product reviews, one per customer and product.';
