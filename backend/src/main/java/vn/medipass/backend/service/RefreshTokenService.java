package vn.medipass.backend.service;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.SecureRandom;
import java.util.Base64;
import java.util.List;
import java.util.UUID;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;
import vn.medipass.backend.domain.Account;
import vn.medipass.backend.domain.RefreshToken;
import vn.medipass.backend.repo.AccountRepository;
import vn.medipass.backend.repo.RefreshTokenRepository;
import vn.medipass.backend.security.JwtService;

@Service
public class RefreshTokenService {
    private static final long REFRESH_LIFETIME_MS = 30L * 24 * 60 * 60 * 1000;
    private static final SecureRandom RANDOM = new SecureRandom();
    private final RefreshTokenRepository tokens;
    private final AccountRepository accounts;
    private final JwtService jwt;
    private final AuditService audit;

    public RefreshTokenService(
        RefreshTokenRepository tokens,
        AccountRepository accounts,
        JwtService jwt,
        AuditService audit
    ) {
        this.tokens = tokens;
        this.accounts = accounts;
        this.jwt = jwt;
        this.audit = audit;
    }

    @Transactional
    public IssuedSession issue(Account account, String rawDeviceId) {
        long now = System.currentTimeMillis();
        String deviceId = normalizeDeviceId(rawDeviceId);
        String rawToken = newRefreshToken();

        RefreshToken stored = new RefreshToken();
        stored.id = UUID.randomUUID().toString();
        stored.tokenHash = sha256(rawToken);
        stored.accountId = account.id;
        stored.deviceId = deviceId;
        stored.issuedAtEpochMs = now;
        stored.expiresAtEpochMs = now + REFRESH_LIFETIME_MS;
        stored.tokenVersion = account.tokenVersion;
        tokens.save(stored);

        JwtService.IssuedToken access = jwt.issue(account, deviceId);
        return new IssuedSession(access.value(), access.expiresAtEpochMs(), rawToken, stored.expiresAtEpochMs);
    }

    @Transactional(noRollbackFor = ResponseStatusException.class)
    public IssuedSession rotate(String rawToken, String rawDeviceId) {
        if (rawToken == null || rawToken.isBlank()) throw unauthorized();
        String hash = sha256(rawToken.trim());
        RefreshToken stored = tokens.findLockedByTokenHash(hash).orElseThrow(RefreshTokenService::unauthorized);
        Account account = accounts.findById(stored.accountId).orElseThrow(RefreshTokenService::unauthorized);
        long now = System.currentTimeMillis();

        if (stored.usedAtEpochMs != null) {
            invalidateAccountSessions(account, stored.deviceId, "Đã phát hiện dùng lại refresh token đã xoay");
            throw unauthorized();
        }
        if (!account.enabled || stored.revokedAtEpochMs != null || stored.expiresAtEpochMs <= now
            || stored.tokenVersion != account.tokenVersion) {
            stored.revokedAtEpochMs = stored.revokedAtEpochMs == null ? now : stored.revokedAtEpochMs;
            tokens.save(stored);
            throw unauthorized();
        }

        String deviceId = normalizeDeviceId(rawDeviceId);
        if (!MessageDigest.isEqual(
            stored.deviceId.getBytes(StandardCharsets.US_ASCII),
            deviceId.getBytes(StandardCharsets.US_ASCII)
        )) {
            invalidateAccountSessions(account, stored.deviceId, "Refresh token được gửi từ app-install khác");
            throw unauthorized();
        }

        stored.usedAtEpochMs = now;
        stored.revokedAtEpochMs = now;
        tokens.save(stored);
        return issue(account, deviceId);
    }

    @Transactional
    public void revokeAll(String accountId) {
        long now = System.currentTimeMillis();
        List<RefreshToken> existing = tokens.findByAccountId(accountId);
        for (RefreshToken token : existing) {
            if (token.revokedAtEpochMs == null) token.revokedAtEpochMs = now;
        }
        tokens.saveAll(existing);
    }

    /** Logs out one app install: its refresh tokens stop working, and so do its access tokens (BN-05). */
    @Transactional
    public void revokeDevice(String accountId, String deviceId) {
        long now = System.currentTimeMillis();
        List<RefreshToken> existing = tokens.findByAccountIdAndDeviceId(accountId, deviceId);
        for (RefreshToken token : existing) {
            if (token.revokedAtEpochMs == null) token.revokedAtEpochMs = now;
        }
        tokens.saveAll(existing);
    }

    private void invalidateAccountSessions(Account account, String deviceId, String reason) {
        account.tokenVersion++;
        accounts.save(account);
        revokeAll(account.id);
        audit.record(account.id, account.id, "REFRESH_TOKEN_REUSE", reason, null, deviceId);
    }

    public static String normalizeDeviceId(String value) {
        if (value == null) return "unknown";
        String candidate = value.trim();
        return candidate.matches("[A-Za-z0-9._-]{16,64}") ? candidate : "unknown";
    }

    private static String newRefreshToken() {
        byte[] bytes = new byte[32];
        RANDOM.nextBytes(bytes);
        return Base64.getUrlEncoder().withoutPadding().encodeToString(bytes);
    }

    private static String sha256(String value) {
        try {
            return java.util.HexFormat.of().formatHex(
                MessageDigest.getInstance("SHA-256").digest(value.getBytes(StandardCharsets.UTF_8))
            );
        } catch (Exception exception) {
            throw new IllegalStateException("SHA-256 is unavailable", exception);
        }
    }

    private static ResponseStatusException unauthorized() {
        return new ResponseStatusException(HttpStatus.UNAUTHORIZED, "Refresh token không hợp lệ hoặc đã hết hạn");
    }

    public record IssuedSession(
        String accessToken,
        long accessExpiresAtEpochMs,
        String refreshToken,
        long refreshExpiresAtEpochMs
    ) {}
}
