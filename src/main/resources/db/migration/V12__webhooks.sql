-- webhooks and webhook_deliveries exist since V1 and are used from here on. Events are signed with the key behind
-- /.well-known/jwks.json, so a webhook has no secret, and answers are not stored, only why a delivery failed.
ALTER TABLE webhooks DROP COLUMN secret_hash;
ALTER TABLE webhook_deliveries DROP COLUMN response_body;
ALTER TABLE webhook_deliveries ADD COLUMN error VARCHAR(40);

DROP INDEX idx_webhook_deliveries_webhook_id;
DROP INDEX idx_webhook_deliveries_status;
CREATE INDEX idx_webhook_deliveries_webhook_id_created_at ON webhook_deliveries (webhook_id, created_at DESC);
CREATE INDEX idx_webhook_deliveries_due ON webhook_deliveries (next_attempt_at) WHERE status = 'pending';
CREATE INDEX idx_webhook_deliveries_created_at ON webhook_deliveries (created_at);
