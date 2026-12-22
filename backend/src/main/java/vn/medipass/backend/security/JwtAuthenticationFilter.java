package vn.medipass.backend.security;

import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.io.IOException;
import java.util.List;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.stereotype.Component;
import org.springframework.web.filter.OncePerRequestFilter;
import vn.medipass.backend.domain.Account;
import vn.medipass.backend.domain.Role;
import vn.medipass.backend.repo.AccountRepository;
import vn.medipass.backend.repo.RefreshTokenRepository;

@Component
public class JwtAuthenticationFilter extends OncePerRequestFilter {
    private final JwtService jwtService;
    private final AccountRepository accounts;
    private final RefreshTokenRepository refreshTokens;

    public JwtAuthenticationFilter(JwtService jwtService, AccountRepository accounts, RefreshTokenRepository refreshTokens) {
        this.jwtService = jwtService;
        this.accounts = accounts;
        this.refreshTokens = refreshTokens;
    }

    @Override
    protected void doFilterInternal(
        HttpServletRequest request,
        HttpServletResponse response,
        FilterChain filterChain
    ) throws ServletException, IOException {
        String authorization = request.getHeader("Authorization");
        if (authorization != null && authorization.startsWith("Bearer ")) {
            try {
                JwtService.TokenClaims claims = jwtService.verify(authorization.substring(7));
                Account account = accounts.findById(claims.subject()).orElse(null);
                if (account != null && account.enabled && account.role.name().equals(claims.role())
                    && account.tokenVersion == claims.version()
                    && deviceStillSignedIn(account.id, claims)) {
                    SessionUser principal = new SessionUser(account.id, account.email, account.displayName, account.role, claims.deviceId());
                    var authentication = new UsernamePasswordAuthenticationToken(
                        principal,
                        null,
                        List.of(new SimpleGrantedAuthority("ROLE_" + account.role.name()))
                    );
                    SecurityContextHolder.getContext().setAuthentication(authentication);
                }
            } catch (JwtService.InvalidTokenException ignored) {
                SecurityContextHolder.clearContext();
            }
        }
        filterChain.doFilter(request, response);
    }

    /**
     * The access token is accepted only while the refresh token it was issued with is still live on that device:
     * after "Đăng xuất" on one phone its old access tokens stop working at once, even if the phone signs in again.
     */
    private boolean deviceStillSignedIn(String accountId, JwtService.TokenClaims claims) {
        if (claims.deviceId() == null) return true;
        return refreshTokens.existsByAccountIdAndDeviceIdAndRevokedAtEpochMsIsNullAndExpiresAtEpochMsGreaterThanAndIssuedAtEpochMsLessThanEqual(
            accountId, claims.deviceId(), System.currentTimeMillis(), claims.issuedAtEpochMs());
    }
}
