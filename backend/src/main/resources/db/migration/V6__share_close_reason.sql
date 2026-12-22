-- Why a share ended, so the doctor's app can say "declined", "revoked" or "expired" instead of one generic message.
ALTER TABLE share_grants ADD COLUMN close_reason VARCHAR(32) NULL;
