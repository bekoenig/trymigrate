-- V34: Ordering column and uniqueness per sibling group. NULLS NOT DISTINCT
-- ensures top-level categories (parent_id IS NULL) cannot share a name either.

ALTER TABLE categories ADD COLUMN sort_order integer NOT NULL DEFAULT 0;
ALTER TABLE categories
    ADD CONSTRAINT ck_categories_sort_order CHECK (sort_order >= 0);
ALTER TABLE categories
    ADD CONSTRAINT uq_categories_parent_name UNIQUE NULLS NOT DISTINCT (parent_id, name);

UPDATE categories
SET sort_order = CASE slug
    WHEN 'electronics' THEN 10
    WHEN 'home-garden' THEN 20
    WHEN 'books' THEN 30
    WHEN 'audio' THEN 10
    WHEN 'headphones' THEN 10
    WHEN 'kitchen' THEN 10
    ELSE 0
END
WHERE sort_order = 0;
