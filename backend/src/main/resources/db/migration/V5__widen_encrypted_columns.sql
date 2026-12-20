-- Encrypted values (enc:v1: + Base64(IV + ciphertext + tag)) are ~1.4x the UTF-8 byte size,
-- and Vietnamese text uses up to 3 bytes per character, so the old VARCHAR sizes overflow.
ALTER TABLE health_records MODIFY content TEXT NOT NULL;
ALTER TABLE health_records MODIFY facility TEXT;
ALTER TABLE health_records MODIFY clinician TEXT;
ALTER TABLE health_records MODIFY diagnosis TEXT;
ALTER TABLE doctor_notes MODIFY content TEXT NOT NULL;
