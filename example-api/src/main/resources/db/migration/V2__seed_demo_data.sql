-- V2: Demo data. Some values are intentionally "messy" so later migrations
-- have real data to normalize, split, deduplicate and transform.

INSERT INTO customers (email, full_name, phone, status, loyalty_points, address_line, city, postal_code, country)
VALUES
    ('alice@example.com', 'Alice Anderson', '+49 30 123456', 'ACTIVE', 120, 'Friedrichstr. 10', 'Berlin', '10117', 'DE'),
    ('bob@example.com', 'Bob Builder', '+49 40 654321', 'ACTIVE', 40, 'Hafenstr. 5', 'Hamburg', '20457', 'DE'),
    ('carol@example.com', 'Carol Chen', '+43 1 987654', 'BLOCKED', 0, 'Ringstr. 1', 'Wien', '1010', 'AT'),
    ('dave@example.com', 'Dave Davis', NULL, 'ACTIVE', 15, 'Main St 42', 'Dublin', 'D01', 'IE'),
    ('erin@example.com', 'Erin', NULL, 'ACTIVE', 5, 'Somewhere 1', 'Paris', '75001', 'FR');

INSERT INTO customer_contacts (customer_id, contact_type, contact_value, is_primary)
SELECT c.id, v.contact_type, v.contact_value, v.is_primary
FROM (VALUES
    ('alice@example.com', 'EMAIL', '  ALICE@example.com ', true),
    ('alice@example.com', 'PHONE', '+49 30 123456', true),
    ('alice@example.com', 'PHONE', '+49 30 123456', false),
    ('bob@example.com', 'EMAIL', 'bob@example.com', false),
    ('bob@example.com', 'PHONE', '+49 40 654321', true),
    ('carol@example.com', 'FAX', '+43 1 000000', false)
) AS v(email, contact_type, contact_value, is_primary)
JOIN customers c ON c.email = v.email;

INSERT INTO categories (parent_id, name, slug, description)
VALUES
    (NULL, 'Electronics', 'electronics', 'All electronic products'),
    (NULL, 'Home & Garden', 'home-garden', 'Products for home and garden'),
    (NULL, 'Books', 'books', 'Books and media');

INSERT INTO categories (parent_id, name, slug, description)
SELECT id, 'Audio', 'audio', 'Audio equipment' FROM categories WHERE slug = 'electronics';

INSERT INTO categories (parent_id, name, slug, description)
SELECT id, 'Headphones', 'headphones', 'Headphones and headsets' FROM categories WHERE slug = 'audio';

INSERT INTO categories (parent_id, name, slug, description)
SELECT id, 'Kitchen', 'kitchen', 'Kitchen tools and accessories' FROM categories WHERE slug = 'home-garden';

INSERT INTO products (sku, name, description, category_id, price, currency, active, attributes)
VALUES
    ('EL-AUD-001', 'Studio Headphones', 'Over-ear studio headphones', (SELECT id FROM categories WHERE slug = 'headphones'), 149.90, 'EUR', true, '{"color":"black","wireless":true}'::jsonb),
    ('EL-AUD-002', 'Bluetooth Speaker', 'Portable Bluetooth speaker', (SELECT id FROM categories WHERE slug = 'audio'), 79.50, 'EUR', true, '{"color":"blue","waterproof":true}'::jsonb),
    ('HG-KIT-001', 'Chef Knife Set', 'Five-piece chef knife set', (SELECT id FROM categories WHERE slug = 'kitchen'), 59.00, 'EUR', true, '{"pieces":5}'::jsonb),
    ('BK-NOV-001', 'SQL Cookbook', 'Practical SQL recipes', (SELECT id FROM categories WHERE slug = 'books'), 39.99, 'EUR', true, '{"pages":650,"language":"en"}'::jsonb),
    ('EL-AUD-003', 'Discontinued Headphones', 'No longer produced', (SELECT id FROM categories WHERE slug = 'headphones'), 99.00, 'USD', false, '{"color":"silver"}'::jsonb);

INSERT INTO product_inventory (product_id, quantity, reorder_level, updated_at)
SELECT p.id, v.quantity, v.reorder_level, now()
FROM (VALUES
    ('EL-AUD-001', 120, 20),
    ('EL-AUD-002', 60, 10),
    ('HG-KIT-001', 35, 5),
    ('BK-NOV-001', 80, 15),
    ('EL-AUD-003', 4, 0)
) AS v(sku, quantity, reorder_level)
JOIN products p ON p.sku = v.sku;

INSERT INTO suppliers (code, name, email, phone)
VALUES
    ('SUP-001', 'Acme Distribution', 'sales@acme.example', '+49 30 111111'),
    ('SUP-002', 'Global Goods GmbH', 'orders@global-goods.example', '+49 40 222222');

INSERT INTO purchase_orders (po_number, supplier_id, status, ordered_at, expected_at)
SELECT v.po_number, s.id, v.status, now() - v.age, v.expected_at
FROM (VALUES
    ('PO-2024-001', 'SUP-001', 'OPEN', interval '10 days', DATE '2026-12-31'),
    ('PO-2024-002', 'SUP-002', 'RECEIVED', interval '40 days', DATE '2026-11-15')
) AS v(po_number, supplier_code, status, age, expected_at)
JOIN suppliers s ON s.code = v.supplier_code;

INSERT INTO purchase_order_lines (purchase_order_id, product_id, quantity, unit_cost)
SELECT po.id, p.id, v.quantity, v.unit_cost
FROM (VALUES
    ('PO-2024-001', 'EL-AUD-001', 50, 89.00),
    ('PO-2024-001', 'EL-AUD-002', 40, 42.00),
    ('PO-2024-002', 'HG-KIT-001', 30, 31.50),
    ('PO-2024-002', 'BK-NOV-001', 60, 21.00)
) AS v(po_number, sku, quantity, unit_cost)
JOIN purchase_orders po ON po.po_number = v.po_number
JOIN products p ON p.sku = v.sku;

INSERT INTO orders (order_number, customer_id, status, currency, subtotal, tax, shipping_address, placed_at)
SELECT v.order_number, c.id, v.status, v.currency, v.subtotal, v.tax,
       c.address_line || ', ' || c.postal_code || ' ' || c.city || ', ' || c.country,
       now() - v.age
FROM (VALUES
    ('ORD-1001', 'alice@example.com', 'PAID',      'EUR', 149.90, 28.48, interval '20 days'),
    ('ORD-1002', 'bob@example.com',   'SHIPPED',   'EUR',  59.00, 11.21, interval '18 days'),
    ('ORD-1003', 'carol@example.com', 'NEW',       'EUR', 159.00, 30.21, interval '5 days'),
    ('ORD-1004', 'dave@example.com',  'CANCELLED', 'EUR',  39.99,  0.00, interval '4 days'),
    ('ORD-1005', 'erin@example.com',  'NEW',       'USD',  99.00,  0.00, interval '1 day')
) AS v(order_number, email, status, currency, subtotal, tax, age)
JOIN customers c ON c.email = v.email;

INSERT INTO order_items (order_id, product_id, quantity, unit_price, discount_amount)
SELECT o.id, p.id, v.quantity, v.unit_price, v.discount_amount
FROM (VALUES
    ('ORD-1001', 'EL-AUD-001', 1, 149.90, 0.00),
    ('ORD-1002', 'HG-KIT-001', 1,  59.00, 5.00),
    ('ORD-1003', 'EL-AUD-002', 2,  79.50, 0.00),
    ('ORD-1004', 'BK-NOV-001', 1,  39.99, 0.00),
    ('ORD-1005', 'EL-AUD-003', 1,  99.00, 0.00)
) AS v(order_number, sku, quantity, unit_price, discount_amount)
JOIN orders o ON o.order_number = v.order_number
JOIN products p ON p.sku = v.sku;

INSERT INTO payments (order_id, amount, currency, method, status, provider_reference, paid_at)
SELECT o.id, v.amount, v.currency, v.method, v.status, v.provider_reference, v.paid_at
FROM (VALUES
    ('ORD-1001', 178.38, 'EUR', 'CARD',          'SUCCEEDED', 'pi_1001', now() - interval '20 days'),
    ('ORD-1002',  70.21, 'EUR', 'CARD',          'SUCCEEDED', 'pi_1002', now() - interval '18 days'),
    ('ORD-1003',  94.61, 'EUR', 'PAYPAL',        'PENDING',   NULL,      NULL),
    ('ORD-1004',  39.99, 'EUR', 'INVOICE',       'FAILED',    'pi_1004', NULL),
    ('ORD-1005',  99.00, 'USD', 'BANK_TRANSFER', 'SUCCEEDED', 'bt_1005', now() - interval '1 day')
) AS v(order_number, amount, currency, method, status, provider_reference, paid_at)
JOIN orders o ON o.order_number = v.order_number;

INSERT INTO reviews (product_id, customer_id, rating, title, body)
SELECT p.id, c.id, v.rating, v.title, v.body
FROM (VALUES
    ('el-aud-001', 'alice@example.com', 5, 'Great sound', 'Very comfortable.'),
    ('el-aud-001', 'bob@example.com',   4, 'Solid',       'Good value for money.'),
    ('hg-kit-001', 'carol@example.com', 2, 'Not sharp',   'Needed sharpening immediately.'),
    ('bk-nov-001', 'alice@example.com', 4, 'Useful',      'Good practical examples.'),
    ('el-aud-002', 'dave@example.com',  3, 'Okay',        'Battery life is average.')
) AS v(sku, email, rating, title, body)
JOIN products p ON p.sku = v.sku
JOIN customers c ON c.email = v.email;

INSERT INTO order_status_log (order_id, status, changed_at, changed_by)
SELECT o.id, v.status, now() - v.age, v.changed_by
FROM (VALUES
    ('ORD-1001', 'NEW',       interval '20 days', 'seed'),
    ('ORD-1001', 'PAID',      interval '19 days', 'payment-service'),
    ('ORD-1002', 'NEW',       interval '18 days', 'seed'),
    ('ORD-1002', 'PAID',      interval '18 days', 'payment-service'),
    ('ORD-1002', 'SHIPPED',   interval '16 days', 'warehouse'),
    ('ORD-1003', 'NEW',       interval '5 days',  'seed'),
    ('ORD-1004', 'NEW',       interval '4 days',  'seed'),
    ('ORD-1004', 'CANCELLED', interval '4 days',  'customer'),
    ('ORD-1005', 'NEW',       interval '1 day',   'seed')
) AS v(order_number, status, age, changed_by)
JOIN orders o ON o.order_number = v.order_number;
