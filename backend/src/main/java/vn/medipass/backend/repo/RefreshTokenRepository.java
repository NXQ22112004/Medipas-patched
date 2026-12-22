package vn.medipass.backend.repo;

import jakarta.persistence.LockModeType;
import java.util.List;
import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import vn.medipass.backend.domain.RefreshToken;

public interface RefreshTokenRepository extends JpaRepository<RefreshToken, String> {
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select token from RefreshToken token where token.tokenHash = :tokenHash")
    Optional<RefreshToken> findLockedByTokenHash(@Param("tokenHash") String tokenHash);

    List<RefreshToken> findByAccountId(String accountId);

    List<RefreshToken> findByAccountIdAndDeviceId(String accountId, String deviceId);

    /** A device stays signed in while it holds a refresh token that is not revoked or expired. */
    boolean existsByAccountIdAndDeviceIdAndRevokedAtEpochMsIsNullAndExpiresAtEpochMsGreaterThanAndIssuedAtEpochMsLessThanEqual(
        String accountId, String deviceId, long now, long accessIssuedAt);
}
