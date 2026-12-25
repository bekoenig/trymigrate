-- V37: Add a data-quality check as NOT VALID first. New writes are checked
-- immediately; existing rows are validated in the next migration.

ALTER TABLE reviews
    ADD CONSTRAINT ck_reviews_rating CHECK (rating BETWEEN 1 AND 5) NOT VALID;
