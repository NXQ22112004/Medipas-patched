package vn.medipass.backend.repo;

import org.springframework.data.repository.query.Param;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.jpa.repository.Lock;
import java.util.Optional;
import jakarta.persistence.LockModeType;
import java.util.List;
import org.springframework.data.jpa.repository.JpaRepository;
import vn.medipass.backend.domain.DoctorNote;

public interface DoctorNoteRepository extends JpaRepository<DoctorNote, String> {
    /** Locked while reviewing, so a double tap cannot store the note twice in the record (BN2-05). */
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select n from DoctorNote n where n.id = :id")
    Optional<DoctorNote> findLockedById(@Param("id") String id);

    List<DoctorNote> findByPatientIdAndStatusOrderByCreatedAtEpochMsDesc(String patientId, String status);
    List<DoctorNote> findByDoctorIdAndStatusOrderByCreatedAtEpochMsDesc(String doctorId, String status);
    List<DoctorNote> findTop50ByDoctorIdOrderByCreatedAtEpochMsDesc(String doctorId);
    List<DoctorNote> findByShareIdAndDoctorIdAndStatus(String shareId, String doctorId, String status);
}
