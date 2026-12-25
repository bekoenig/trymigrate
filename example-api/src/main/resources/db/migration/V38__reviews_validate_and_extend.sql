-- V38: Validate the rating constraint, then add moderation and voting fields.

ALTER TABLE reviews VALIDATE CONSTRAINT ck_reviews_rating;

ALTER TABLE reviews ADD COLUMN is_visible boolean NOT NULL DEFAULT true;
ALTER TABLE reviews ADD COLUMN helpful_votes integer NOT NULL DEFAULT 0;
ALTER TABLE reviews
    ADD CONSTRAINT ck_reviews_helpful_votes CHECK (helpful_votes >= 0);
