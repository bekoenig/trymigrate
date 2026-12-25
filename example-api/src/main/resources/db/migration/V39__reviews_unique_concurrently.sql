-- V39: At most one review per customer and product, created concurrently.

-- flyway:executeInTransaction=false
CREATE UNIQUE INDEX CONCURRENTLY IF NOT EXISTS ux_reviews_product_customer
    ON reviews (product_id, customer_id);
