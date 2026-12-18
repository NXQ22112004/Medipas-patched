ALTER TABLE health_records ADD COLUMN facility VARCHAR(1000);
ALTER TABLE health_records ADD COLUMN clinician VARCHAR(500);
ALTER TABLE health_records ADD COLUMN diagnosis VARCHAR(3000);
ALTER TABLE health_records ADD COLUMN visit_date_epoch_ms BIGINT;
CREATE TABLE email_otp_challenges (
  email VARCHAR(190) NOT NULL PRIMARY KEY,
  code_hash VARCHAR(100) NOT NULL,
  expires_at_epoch_ms BIGINT NOT NULL,
  last_sent_at_epoch_ms BIGINT NOT NULL,
  attempts INTEGER NOT NULL
);
