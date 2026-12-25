-- V28: Expand phase: introduce a PostgreSQL enum type for order status and
-- add a parallel column. The old varchar column remains readable/writable.

CREATE TYPE order_status AS ENUM ('NEW', 'PAID', 'SHIPPED', 'CANCELLED');

ALTER TABLE orders ADD COLUMN status_enum order_status;
