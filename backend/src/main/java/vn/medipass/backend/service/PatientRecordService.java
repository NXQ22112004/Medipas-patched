package vn.medipass.backend.service;

import java.util.List;
import java.util.Set;
import java.util.UUID;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;
import vn.medipass.backend.api.ApiDtos;
import vn.medipass.backend.domain.HealthRecord;
import vn.medipass.backend.domain.Role;
import vn.medipass.backend.repo.HealthRecordRepository;
import vn.medipass.backend.security.SessionUser;

@Service
public class PatientRecordService {
    private static final Set<String> ALLOWED_SCOPES = Set.of(
        "Dị ứng", "Thuốc đang dùng", "Bệnh nền", "Xét nghiệm 3 tháng gần nhất", "Lần khám gần đây"
    );

    private static final long RETRY_WINDOW_MS = 2 * 60_000L;
    private static final long DAY_MS = 24 * 60 * 60_000L;
    private static final long EARLIEST_VISIT_MS = -2_208_988_800_000L; // 01/01/1900

    private final HealthRecordRepository records;
    private final AuditService audit;

    public PatientRecordService(HealthRecordRepository records, AuditService audit) {
        this.records = records;
        this.audit = audit;
    }

    @Transactional(readOnly = true)
    public List<ApiDtos.HealthRecordView> mine(SessionUser patient) {
        requirePatient(patient);
        return records.findByPatientIdOrderByRecordedAtEpochMsDesc(patient.id()).stream()
            .map(PatientRecordService::view)
            .toList();
    }

    @Transactional
    public ApiDtos.HealthRecordView create(SessionUser patient, ApiDtos.CreateHealthRecordRequest request) {
        requirePatient(patient);
        if (!ALLOWED_SCOPES.contains(request.scope())) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Loại hồ sơ không hợp lệ");
        }
        requirePlausibleVisitDate(request.visitDateEpochMs());
        HealthRecord record = new HealthRecord();
        record.id = UUID.randomUUID().toString();
        record.patientId = patient.id();
        record.scope = request.scope();
        record.title = request.title().trim();
        record.content = request.content().trim();
        record.facility = blankToNull(request.facility());
        record.clinician = blankToNull(request.clinician());
        record.diagnosis = blankToNull(request.diagnosis());
        record.visitDateEpochMs = request.visitDateEpochMs();
        record.recordedAtEpochMs = System.currentTimeMillis();
        // The answer can get lost on a weak network and the patient presses "Lưu" again: same content within two
        // minutes is that retry, not a second record (BN2-06).
        for (HealthRecord recent : records.findByPatientIdOrderByRecordedAtEpochMsDesc(patient.id())) {
            if (recent.recordedAtEpochMs < record.recordedAtEpochMs - RETRY_WINDOW_MS) break;
            if (sameContent(recent, record)) return view(recent);
        }
        records.save(record);
        audit.record(patient.id(), patient.id(), "HEALTH_RECORD_CREATED", "Bệnh nhân thêm một mục hồ sơ");
        return view(record);
    }

    /** A patient corrects a record typed wrongly (BN-04). Only their own records can be changed. */
    @Transactional
    public ApiDtos.HealthRecordView update(SessionUser patient, String recordId, ApiDtos.CreateHealthRecordRequest request) {
        requirePatient(patient);
        if (!ALLOWED_SCOPES.contains(request.scope())) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Loại hồ sơ không hợp lệ");
        }
        requirePlausibleVisitDate(request.visitDateEpochMs());
        HealthRecord record = owned(patient, recordId);
        record.scope = request.scope();
        record.title = request.title().trim();
        record.content = request.content().trim();
        record.facility = blankToNull(request.facility());
        record.clinician = blankToNull(request.clinician());
        record.diagnosis = blankToNull(request.diagnosis());
        record.visitDateEpochMs = request.visitDateEpochMs();
        records.save(record);
        audit.record(patient.id(), patient.id(), "HEALTH_RECORD_UPDATED", "Bệnh nhân sửa một mục hồ sơ", record.id);
        return view(record);
    }

    /** A patient removes a record they added by mistake (BN-04). */
    @Transactional
    public void delete(SessionUser patient, String recordId) {
        requirePatient(patient);
        HealthRecord record = owned(patient, recordId);
        records.delete(record);
        audit.record(patient.id(), patient.id(), "HEALTH_RECORD_DELETED", "Bệnh nhân xóa một mục hồ sơ", record.id);
    }

    private HealthRecord owned(SessionUser patient, String recordId) {
        HealthRecord record = records.findById(recordId).orElse(null);
        // Someone else's record answers like a missing one, so record ids cannot be probed.
        if (record == null || !record.patientId.equals(patient.id())) {
            throw new ResponseStatusException(HttpStatus.NOT_FOUND, "Không tìm thấy hồ sơ");
        }
        return record;
    }

    private static ApiDtos.HealthRecordView view(HealthRecord record) {
        return new ApiDtos.HealthRecordView(
            record.id, record.scope, record.title, record.content, record.recordedAtEpochMs,
            record.facility, record.clinician, record.diagnosis, record.visitDateEpochMs
        );
    }

    private static boolean sameContent(HealthRecord a, HealthRecord b) {
        return java.util.Objects.equals(a.scope, b.scope) && java.util.Objects.equals(a.title, b.title)
            && java.util.Objects.equals(a.content, b.content) && java.util.Objects.equals(a.facility, b.facility)
            && java.util.Objects.equals(a.clinician, b.clinician) && java.util.Objects.equals(a.diagnosis, b.diagnosis)
            && java.util.Objects.equals(a.visitDateEpochMs, b.visitDateEpochMs);
    }

    /** One day of slack for time zones ahead of the server (BN2-07). */
    private static void requirePlausibleVisitDate(Long visitDate) {
        if (visitDate != null && (visitDate < EARLIEST_VISIT_MS || visitDate > System.currentTimeMillis() + DAY_MS)) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Ngày khám không hợp lệ hoặc ở tương lai");
        }
    }

    private static String blankToNull(String value) {
        return value == null || value.isBlank() ? null : value.trim();
    }

    private static void requirePatient(SessionUser user) {
        if (user.role() != Role.PATIENT) throw new ResponseStatusException(HttpStatus.FORBIDDEN, "Chỉ bệnh nhân được sửa hồ sơ");
    }
}
