package vn.medipass.backend.domain;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Index;
import jakarta.persistence.Table;

@Entity
@Table(name = "audit_events", indexes = {
    @Index(name = "idx_audit_subject_id", columnList = "subject_patient_id,id"),
    @Index(name = "idx_audit_actor_id", columnList = "actor_id,id")
})
public class AuditEvent {
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    public Long id;

    @Column(nullable = false, length = 64)
    public String actorId;

    @Column(nullable = false, length = 64)
    public String subjectPatientId;

    @Column(nullable = false, length = 80)
    public String action;

    @Column(nullable = false, length = 240)
    public String detail;

    @Column(name = "resource_id", nullable = false, length = 120)
    public String resourceId = "";

    @Column(name = "schema_version", nullable = false)
    public int schemaVersion = 1;

    @Column(nullable = false, length = 120)
    public String device;

    @Column(name = "device_info", nullable = false, length = 160)
    public String deviceInfo = "unknown";

    @Column(nullable = false)
    public long occurredAtEpochMs;

    @Column(nullable = false, length = 64)
    public String previousHash;

    @Column(nullable = false, length = 64)
    public String hash;
}
