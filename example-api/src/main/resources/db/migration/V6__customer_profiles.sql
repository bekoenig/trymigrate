-- V6: Optional 1:1 extension of customers using a shared primary key.
-- Also demonstrates JSONB for flexible, per-customer preferences.

CREATE TABLE customer_profiles (
    customer_id      bigint      PRIMARY KEY,
    birth_date       date,
    marketing_opt_in boolean     NOT NULL DEFAULT false,
    preferences      jsonb       NOT NULL DEFAULT '{}'::jsonb,
    created_at       timestamptz NOT NULL DEFAULT now(),
    updated_at       timestamptz NOT NULL DEFAULT now(),
    CONSTRAINT fk_customer_profiles_customer
        FOREIGN KEY (customer_id) REFERENCES customers (id) ON DELETE CASCADE,
    CONSTRAINT ck_customer_profiles_birth_date
        CHECK (birth_date IS NULL OR birth_date >= DATE '1900-01-01')
);

INSERT INTO customer_profiles (customer_id, marketing_opt_in, preferences, created_at, updated_at)
SELECT id,
       loyalty_points >= 40,
       jsonb_build_object(
           'locale',
           CASE country
               WHEN 'DE' THEN 'de-DE'
               WHEN 'AT' THEN 'de-AT'
               WHEN 'FR' THEN 'fr-FR'
               WHEN 'IE' THEN 'en-IE'
               ELSE 'en-US'
           END
       ),
       created_at,
       updated_at
FROM customers;
