package vn.medipass.backend.domain;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Index;
import jakarta.persistence.Table;

@Entity
@Table(name = "refresh_tokens", indexes = {
    @Index(name = "idx_refresh_token_hash", columnList = "token_hash", unique = true),
    @Index(name = "idx_refresh_account_device", columnList = "account_id,device_id")
})
public class RefreshToken {
    @Id
    @Column(nullable = false, length = 36)
    public String id;

    @Column(name = "token_hash", nullable = false, length = 64, unique = true)
    public String tokenHash;

    @Column(name = "account_id", nullable = false, length = 64)
    public String accountId;

    @Column(name = "device_id", nullable = false, length = 64)
    public String deviceId;

    @Column(name = "issued_at_epoch_ms", nullable = false)
    public long issuedAtEpochMs;

    @Column(name = "expires_at_epoch_ms", nullable = false)
    public long expiresAtEpochMs;

    @Column(name = "token_version", nullable = false)
    public int tokenVersion;

    @Column(name = "used_at_epoch_ms")
    public Long usedAtEpochMs;

    @Column(name = "revoked_at_epoch_ms")
    public Long revokedAtEpochMs;
}
