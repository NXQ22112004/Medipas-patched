CREATE TABLE accounts (
  id VARCHAR(64) NOT NULL PRIMARY KEY, email VARCHAR(190) NOT NULL UNIQUE, password_hash VARCHAR(255) NOT NULL,
  display_name VARCHAR(120) NOT NULL, organization VARCHAR(160), role VARCHAR(16) NOT NULL, enabled BOOLEAN NOT NULL DEFAULT TRUE,
  doctor_approved BOOLEAN NOT NULL DEFAULT FALSE, failed_login_attempts INTEGER NOT NULL DEFAULT 0,
  token_version INTEGER NOT NULL DEFAULT 0, locked_until_epoch_ms BIGINT
);
CREATE TABLE audit_events (
  id BIGINT NOT NULL AUTO_INCREMENT PRIMARY KEY, actor_id VARCHAR(64) NOT NULL, subject_patient_id VARCHAR(64) NOT NULL,
  action VARCHAR(80) NOT NULL, detail VARCHAR(240) NOT NULL, device VARCHAR(120) NOT NULL, occurred_at_epoch_ms BIGINT NOT NULL,
  previous_hash VARCHAR(64) NOT NULL, hash VARCHAR(64) NOT NULL
);
CREATE INDEX idx_audit_subject_id ON audit_events(subject_patient_id, id);
CREATE INDEX idx_audit_actor_id ON audit_events(actor_id, id);
CREATE TABLE health_records (
  id VARCHAR(64) NOT NULL PRIMARY KEY, patient_id VARCHAR(64) NOT NULL, scope VARCHAR(80) NOT NULL,
  title VARCHAR(160) NOT NULL, content VARCHAR(6000) NOT NULL, recorded_at_epoch_ms BIGINT NOT NULL
);
CREATE INDEX idx_record_patient_scope ON health_records(patient_id, scope);
CREATE TABLE share_grants (
  id VARCHAR(64) NOT NULL PRIMARY KEY, token_hash VARCHAR(64) NOT NULL UNIQUE, patient_id VARCHAR(64) NOT NULL,
  doctor_id VARCHAR(64), scopes_csv VARCHAR(500) NOT NULL, duration_minutes INTEGER NOT NULL, allow_notes BOOLEAN NOT NULL,
  status VARCHAR(32) NOT NULL, created_at_epoch_ms BIGINT NOT NULL, qr_expires_at_epoch_ms BIGINT NOT NULL,
  access_expires_at_epoch_ms BIGINT, consumed_at_epoch_ms BIGINT, closed_at_epoch_ms BIGINT
);
CREATE INDEX idx_share_patient_status ON share_grants(patient_id, status);
CREATE INDEX idx_share_doctor_status ON share_grants(doctor_id, status);
CREATE TABLE doctor_notes (
  id VARCHAR(64) NOT NULL PRIMARY KEY, share_id VARCHAR(64) NOT NULL, patient_id VARCHAR(64) NOT NULL,
  doctor_id VARCHAR(64) NOT NULL, content VARCHAR(6000) NOT NULL, status VARCHAR(16) NOT NULL,
  created_at_epoch_ms BIGINT NOT NULL, reviewed_at_epoch_ms BIGINT
);
CREATE INDEX idx_note_patient_status ON doctor_notes(patient_id, status);
CREATE INDEX idx_note_doctor ON doctor_notes(doctor_id);
