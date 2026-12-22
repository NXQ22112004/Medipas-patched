package vn.medipass.backend.repo;

import java.util.List;
import org.springframework.data.jpa.repository.JpaRepository;
import vn.medipass.backend.domain.DoctorNote;

public interface DoctorNoteRepository extends JpaRepository<DoctorNote, String> {
    List<DoctorNote> findByPatientIdAndStatusOrderByCreatedAtEpochMsDesc(String patientId, String status);
    List<DoctorNote> findByDoctorIdAndStatusOrderByCreatedAtEpochMsDesc(String doctorId, String status);
    List<DoctorNote> findTop50ByDoctorIdOrderByCreatedAtEpochMsDesc(String doctorId);
    List<DoctorNote> findByShareIdAndDoctorIdAndStatus(String shareId, String doctorId, String status);
}
