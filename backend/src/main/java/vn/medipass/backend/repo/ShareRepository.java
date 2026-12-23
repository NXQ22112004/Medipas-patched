package vn.medipass.backend.repo;

import jakarta.persistence.LockModeType;
import java.util.List;
import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import vn.medipass.backend.domain.ShareGrant;

public interface ShareRepository extends JpaRepository<ShareGrant, String> {
    /** For every change of state: two answers sent at the same moment must be handled one after the other (BN2-04). */
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select s from ShareGrant s where s.id = :id")
    Optional<ShareGrant> findLockedById(@Param("id") String id);

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select s from ShareGrant s where s.tokenHash = :tokenHash")
    Optional<ShareGrant> findLockedByTokenHash(@Param("tokenHash") String tokenHash);

    List<ShareGrant> findByPatientIdOrderByCreatedAtEpochMsDesc(String patientId);
    List<ShareGrant> findByPatientIdAndStatusOrderByCreatedAtEpochMsDesc(String patientId, vn.medipass.backend.domain.ShareStatus status);
    List<ShareGrant> findByDoctorIdAndCreatedAtEpochMsGreaterThanOrderByCreatedAtEpochMsDesc(String doctorId, long createdAfterEpochMs);
    List<ShareGrant> findByDoctorIdAndStatusInOrderByCreatedAtEpochMsDesc(String doctorId, java.util.Collection<vn.medipass.backend.domain.ShareStatus> statuses);
    List<ShareGrant> findByDoctorIdAndStatusOrderByCreatedAtEpochMsDesc(String doctorId, vn.medipass.backend.domain.ShareStatus status);
}
