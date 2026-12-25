-- V31: Enum evolution: add a new value in its own migration/transaction so it
-- can be used by subsequent statements after commit.

ALTER TYPE order_status ADD VALUE IF NOT EXISTS 'REFUNDED';
