-- V17: Contract phase after backfilling product_prices.

ALTER TABLE products
    DROP COLUMN price,
    DROP COLUMN currency;
