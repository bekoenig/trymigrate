-- V4: Migrate phase: backfill the new name columns for existing rows.
-- The trigger from V3 is only attached to updates of full_name, so this update
-- derives the values explicitly with the same splitting rule.

UPDATE customers
SET first_name = NULLIF(split_part(btrim(full_name), ' ', 1), ''),
    last_name  = NULLIF(
        btrim(substr(btrim(full_name), length(split_part(btrim(full_name), ' ', 1)) + 1)),
        ''
    )
WHERE first_name IS NULL;
