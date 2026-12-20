package vn.medipass.backend.domain;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Index;
import jakarta.persistence.Table;

@Entity
@Table(name = "health_records", indexes = @Index(name = "idx_record_patient_scope", columnList = "patient_id,scope"))
public class HealthRecord {
    @Id
    public String id;

    @Column(nullable = false, length = 64)
    public String patientId;

    @Column(nullable = false, length = 80)
    public String scope;

    @Column(nullable = false, length = 160)
    public String title;

    @jakarta.persistence.Convert(converter = EncryptedTextConverter.class)
    @Column(nullable = false, columnDefinition = "TEXT")
    public String content;

    @jakarta.persistence.Convert(converter = EncryptedTextConverter.class)
    @Column(columnDefinition = "TEXT")
    public String facility;

    @jakarta.persistence.Convert(converter = EncryptedTextConverter.class)
    @Column(columnDefinition = "TEXT")
    public String clinician;

    @jakarta.persistence.Convert(converter = EncryptedTextConverter.class)
    @Column(columnDefinition = "TEXT")
    public String diagnosis;

    @Column
    public Long visitDateEpochMs;

    @Column(nullable = false)
    public long recordedAtEpochMs;
}
