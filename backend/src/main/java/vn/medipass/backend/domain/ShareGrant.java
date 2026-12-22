package vn.medipass.backend.domain;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.Id;
import jakarta.persistence.Index;
import jakarta.persistence.Table;

@Entity
@Table(name = "share_grants", indexes = {
    @Index(name = "idx_share_token_hash", columnList = "token_hash", unique = true),
    @Index(name = "idx_share_patient_status", columnList = "patient_id,status"),
    @Index(name = "idx_share_doctor_status", columnList = "doctor_id,status")
})
public class ShareGrant {
    @Id
    public String id;

    @Column(nullable = false, length = 64, unique = true)
    public String tokenHash;

    @Column(nullable = false, length = 64)
    public String patientId;

    @Column(length = 64)
    public String doctorId;

    @Column(nullable = false, length = 500)
    public String scopesCsv;

    @Column(nullable = false)
    public int durationMinutes;

    @Column(nullable = false)
    public boolean allowNotes;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 32)
    public ShareStatus status;

    @Column(nullable = false)
    public long createdAtEpochMs;

    @Column(nullable = false)
    public long qrExpiresAtEpochMs;

    public Long accessExpiresAtEpochMs;
    public Long consumedAtEpochMs;
    public Long closedAtEpochMs;

    /** DECLINED, REVOKED_BY_PATIENT, EXPIRED, QR_CANCELLED or DOCTOR_DISABLED; null while the share is open. */
    @Column(length = 32)
    public String closeReason;
}
