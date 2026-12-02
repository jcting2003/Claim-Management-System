ALTER TABLE idempotency_record ADD COLUMN response jsonb NOT NULL DEFAULT '{}';
