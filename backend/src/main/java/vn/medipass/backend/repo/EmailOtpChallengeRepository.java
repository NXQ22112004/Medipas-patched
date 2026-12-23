package vn.medipass.backend.repo;

import org.springframework.data.repository.query.Param;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.jpa.repository.Lock;
import java.util.Optional;
import jakarta.persistence.LockModeType;
import org.springframework.data.jpa.repository.JpaRepository;
import vn.medipass.backend.domain.EmailOtpChallenge;

public interface EmailOtpChallengeRepository extends JpaRepository<EmailOtpChallenge, String> {
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select c from EmailOtpChallenge c where c.email = :email")
    Optional<EmailOtpChallenge> findLockedByEmail(@Param("email") String email);
}
