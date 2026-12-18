package vn.medipass.backend.repo;

import java.util.Collection;
import java.util.List;
import org.springframework.data.jpa.repository.JpaRepository;
import vn.medipass.backend.domain.HealthRecord;

public interface HealthRecordRepository extends JpaRepository<HealthRecord, String> {
    List<HealthRecord> findByPatientIdOrderByRecordedAtEpochMsDesc(String patientId);
    List<HealthRecord> findByPatientIdAndScopeInOrderByRecordedAtEpochMsDesc(String patientId, Collection<String> scopes);
}
