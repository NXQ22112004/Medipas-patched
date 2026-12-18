package vn.medipass.backend.repo;

import org.springframework.data.jpa.repository.JpaRepository;
import vn.medipass.backend.domain.EmailOtpChallenge;

public interface EmailOtpChallengeRepository extends JpaRepository<EmailOtpChallenge, String> {}
