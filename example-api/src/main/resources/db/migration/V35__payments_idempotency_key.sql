-- V35: Expand phase for idempotent payment creation. Backfill legacy rows with
-- their provider reference or a deterministic surrogate key.

ALTER TABLE payments ADD COLUMN idempotency_key text;

UPDATE payments
SET idempotency_key = COALESCE(provider_reference, 'legacy-payment-' || id)
WHERE idempotency_key IS NULL;
