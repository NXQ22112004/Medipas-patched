package vn.medipass.backend.domain;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Index;
import jakarta.persistence.Table;

@Entity
@Table(name = "doctor_notes", indexes = {
    @Index(name = "idx_note_patient_status", columnList = "patient_id,status"),
    @Index(name = "idx_note_doctor", columnList = "doctor_id")
})
public class DoctorNote {
    @Id
    public String id;

    @Column(nullable = false, length = 64)
    public String shareId;

    @Column(nullable = false, length = 64)
    public String patientId;

    @Column(nullable = false, length = 64)
    public String doctorId;

    @jakarta.persistence.Convert(converter = EncryptedTextConverter.class)
    @Column(nullable = false, columnDefinition = "TEXT")
    public String content;

    @Column(nullable = false, length = 16)
    public String status = "PENDING";

    @Column(nullable = false)
    public long createdAtEpochMs;

    public Long reviewedAtEpochMs;
}
