package vn.medipass.backend.repo;

import java.util.Collection;
import java.util.List;
import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;
import vn.medipass.backend.domain.AuditEvent;

public interface AuditRepository extends JpaRepository<AuditEvent, Long> {
    Optional<AuditEvent> findTopByOrderByIdDesc();
    List<AuditEvent> findAllByOrderByIdAsc();
    List<AuditEvent> findBySubjectPatientIdOrderByIdDesc(String subjectPatientId);
    List<AuditEvent> findByActorIdOrderByIdDesc(String actorId);
    List<AuditEvent> findByActionInOrderByIdDesc(Collection<String> actions);
}
