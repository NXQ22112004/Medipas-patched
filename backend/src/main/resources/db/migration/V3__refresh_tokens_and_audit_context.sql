CREATE TABLE refresh_tokens (
  id VARCHAR(36) NOT NULL PRIMARY KEY,
  token_hash VARCHAR(64) NOT NULL UNIQUE,
  account_id VARCHAR(64) NOT NULL,
  device_id VARCHAR(64) NOT NULL,
  issued_at_epoch_ms BIGINT NOT NULL,
  expires_at_epoch_ms BIGINT NOT NULL,
  token_version INTEGER NOT NULL,
  used_at_epoch_ms BIGINT,
  revoked_at_epoch_ms BIGINT
);
CREATE INDEX idx_refresh_account_device ON refresh_tokens(account_id, device_id);

ALTER TABLE audit_events ADD COLUMN resource_id VARCHAR(120) NOT NULL DEFAULT '';
ALTER TABLE audit_events ADD COLUMN schema_version INTEGER NOT NULL DEFAULT 1;
