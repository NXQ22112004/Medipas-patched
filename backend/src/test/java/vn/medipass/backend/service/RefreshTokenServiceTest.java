package vn.medipass.backend.service;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.eq;
import static org.mockito.Mockito.isNull;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.util.ArrayList;
import java.util.HexFormat;
import java.util.List;
import java.util.Optional;
import org.junit.jupiter.api.Test;
import org.springframework.web.server.ResponseStatusException;
import vn.medipass.backend.domain.Account;
import vn.medipass.backend.domain.RefreshToken;
import vn.medipass.backend.repo.AccountRepository;
import vn.medipass.backend.repo.RefreshTokenRepository;
import vn.medipass.backend.security.JwtService;

class RefreshTokenServiceTest {
    @Test
    void rotatesTokensAndRevokesSessionsWhenAUsedTokenIsReplayed() throws Exception {
        RefreshTokenRepository tokenRepository = mock(RefreshTokenRepository.class);
        AccountRepository accountRepository = mock(AccountRepository.class);
        JwtService jwt = mock(JwtService.class);
        AuditService audit = mock(AuditService.class);
        Account account = new Account();
        account.id = "patient-1";
        account.tokenVersion = 0;
        String deviceId = "install-1234567890";
        List<RefreshToken> storedTokens = new ArrayList<>();

        when(tokenRepository.save(any(RefreshToken.class))).thenAnswer(invocation -> {
            RefreshToken value = invocation.getArgument(0);
            if (storedTokens.stream().noneMatch(token -> token.id.equals(value.id))) storedTokens.add(value);
            return value;
        });
        when(tokenRepository.findLockedByTokenHash(anyString())).thenAnswer(invocation -> {
            String hash = invocation.getArgument(0);
            return storedTokens.stream().filter(token -> token.tokenHash.equals(hash)).findFirst();
        });
        when(tokenRepository.findByAccountId(account.id)).thenAnswer(invocation -> List.copyOf(storedTokens));
        when(accountRepository.findById(account.id)).thenReturn(Optional.of(account));
        when(accountRepository.save(any(Account.class))).thenAnswer(invocation -> invocation.getArgument(0));
        when(jwt.issue(org.mockito.ArgumentMatchers.eq(account), org.mockito.ArgumentMatchers.anyString())).thenReturn(
            new JwtService.IssuedToken("access-1", System.currentTimeMillis() + 60_000),
            new JwtService.IssuedToken("access-2", System.currentTimeMillis() + 60_000)
        );

        RefreshTokenService service = new RefreshTokenService(tokenRepository, accountRepository, jwt, audit);
        RefreshTokenService.IssuedSession first = service.issue(account, deviceId);
        RefreshToken storedFirst = storedTokens.get(0);
        assertEquals(64, storedFirst.tokenHash.length());
        assertNotEquals(first.refreshToken(), storedFirst.tokenHash);

        RefreshTokenService.IssuedSession rotated = service.rotate(first.refreshToken(), deviceId);
        assertNotEquals(first.refreshToken(), rotated.refreshToken());
        assertEquals(2, storedTokens.size());
        assertTrue(storedFirst.usedAtEpochMs != null);

        assertThrows(ResponseStatusException.class, () -> service.rotate(first.refreshToken(), deviceId));
        assertEquals(1, account.tokenVersion);
        assertTrue(storedTokens.stream().allMatch(token -> token.revokedAtEpochMs != null));
        verify(audit).record(
            eq(account.id), eq(account.id), eq("REFRESH_TOKEN_REUSE"), anyString(), isNull(), eq(deviceId)
        );
    }

    @Test
    void bindsRefreshTokenToTheAppInstallId() {
        RefreshTokenRepository tokenRepository = mock(RefreshTokenRepository.class);
        AccountRepository accountRepository = mock(AccountRepository.class);
        JwtService jwt = mock(JwtService.class);
        AuditService audit = mock(AuditService.class);
        Account account = new Account();
        account.id = "patient-2";
        String originalDevice = "install-1234567890";
        String otherDevice = "install-0987654321";
        List<RefreshToken> storedTokens = new ArrayList<>();
        when(tokenRepository.save(any(RefreshToken.class))).thenAnswer(invocation -> {
            RefreshToken value = invocation.getArgument(0);
            storedTokens.add(value);
            return value;
        });
        when(tokenRepository.findLockedByTokenHash(anyString())).thenAnswer(invocation -> {
            String hash = invocation.getArgument(0);
            return storedTokens.stream().filter(token -> token.tokenHash.equals(hash)).findFirst();
        });
        when(tokenRepository.findByAccountId(account.id)).thenAnswer(invocation -> List.copyOf(storedTokens));
        when(accountRepository.findById(account.id)).thenReturn(Optional.of(account));
        when(accountRepository.save(any(Account.class))).thenAnswer(invocation -> invocation.getArgument(0));
        when(jwt.issue(org.mockito.ArgumentMatchers.eq(account), org.mockito.ArgumentMatchers.anyString())).thenReturn(new JwtService.IssuedToken("access", System.currentTimeMillis() + 60_000));

        RefreshTokenService service = new RefreshTokenService(tokenRepository, accountRepository, jwt, audit);
        RefreshTokenService.IssuedSession issued = service.issue(account, originalDevice);
        assertThrows(ResponseStatusException.class, () -> service.rotate(issued.refreshToken(), otherDevice));
        assertEquals(1, account.tokenVersion);
        assertTrue(storedTokens.get(0).revokedAtEpochMs != null);
    }
}
