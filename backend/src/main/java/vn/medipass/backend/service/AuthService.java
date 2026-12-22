package vn.medipass.backend.service;

import org.springframework.http.HttpStatus;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;
import vn.medipass.backend.api.ApiDtos;
import vn.medipass.backend.domain.Account;
import vn.medipass.backend.repo.AccountRepository;
import vn.medipass.backend.security.SessionUser;

@Service
public class AuthService {
    private static final int MAX_FAILURES = 5;
    private static final String DUMMY_HASH = new org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder(12).encode("medipass-dummy-password");
    private static final long LOCK_MILLIS = 15 * 60_000L;

    private final AccountRepository accounts;
    private final PasswordEncoder passwords;
    private final RefreshTokenService refreshTokens;
    private final AuditService audit;

    public AuthService(
        AccountRepository accounts,
        PasswordEncoder passwords,
        RefreshTokenService refreshTokens,
        AuditService audit
    ) {
        this.accounts = accounts;
        this.passwords = passwords;
        this.refreshTokens = refreshTokens;
        this.audit = audit;
    }

    @Transactional(noRollbackFor = ResponseStatusException.class)
    public ApiDtos.LoginResponse login(ApiDtos.LoginRequest request, String deviceId) {
        long now = System.currentTimeMillis();
        Account account = accounts.findByEmailIgnoreCase(request.email().trim()).orElse(null);
        if (account == null) {
            passwords.matches(request.password(), DUMMY_HASH);
            audit.record("system", "system", "LOGIN_FAILED", "Không xác thực được tài khoản");
            throw new ResponseStatusException(HttpStatus.UNAUTHORIZED, "Email hoặc mật khẩu không đúng");
        }
        if (account.lockedUntilEpochMs != null && account.lockedUntilEpochMs > now) {
            audit.record("system", account.id, "ACCOUNT_LOCKED", "Tài khoản đang bị khóa tạm thời");
            passwords.matches(request.password(), DUMMY_HASH);
            // Same answer as a wrong password so a lock does not reveal that the account exists.
            throw new ResponseStatusException(HttpStatus.UNAUTHORIZED, "Email hoặc mật khẩu không đúng");
        }
        boolean passwordOk = passwords.matches(request.password(), account.passwordHash);
        if (passwordOk && !account.enabled && account.role.name().equals("DOCTOR")) {
            // Correct password on a rejected/withdrawn doctor account: say so instead of "wrong password",
            // and do not count it as a failed attempt (otherwise the doctor locks the account by retrying).
            audit.record(account.id, account.id, "LOGIN_FAILED", "Tài khoản bác sĩ đã bị admin từ chối hoặc thu hồi");
            throw new ResponseStatusException(HttpStatus.FORBIDDEN, "Tài khoản bác sĩ đã bị quản trị viên từ chối hoặc thu hồi quyền");
        }
        if (!account.enabled || !passwordOk) {
            account.failedLoginAttempts++;
            if (account.failedLoginAttempts >= MAX_FAILURES) {
                account.lockedUntilEpochMs = now + LOCK_MILLIS;
                account.failedLoginAttempts = 0;
                audit.record("system", account.id, "ACCOUNT_LOCKED", "Khóa 15 phút sau nhiều lần đăng nhập sai");
            } else {
                audit.record("system", account.id, "LOGIN_FAILED", "Không xác thực được tài khoản");
            }
            accounts.save(account);
            throw new ResponseStatusException(HttpStatus.UNAUTHORIZED, "Email hoặc mật khẩu không đúng");
        }
        if (account.role.name().equals("DOCTOR") && !account.doctorApproved) {
            audit.record(account.id, account.id, "LOGIN_FAILED", "Tài khoản bác sĩ chưa được admin duyệt");
            throw new ResponseStatusException(HttpStatus.FORBIDDEN, "Tài khoản bác sĩ đang chờ admin duyệt");
        }
        account.failedLoginAttempts = 0;
        account.lockedUntilEpochMs = null;
        accounts.save(account);
        audit.record(account.id, account.id, "LOGIN_SUCCESS", "Đăng nhập thành công");
        RefreshTokenService.IssuedSession issued = refreshTokens.issue(account, deviceId);
        return new ApiDtos.LoginResponse(
            issued.accessToken(),
            "Bearer",
            issued.accessExpiresAtEpochMs(),
            issued.refreshToken(),
            issued.refreshExpiresAtEpochMs(),
            view(account)
        );
    }

    public ApiDtos.RefreshResponse refresh(ApiDtos.RefreshRequest request, String deviceId) {
        RefreshTokenService.IssuedSession issued = refreshTokens.rotate(request.refreshToken(), deviceId);
        return new ApiDtos.RefreshResponse(
            issued.accessToken(),
            "Bearer",
            issued.accessExpiresAtEpochMs(),
            issued.refreshToken(),
            issued.refreshExpiresAtEpochMs()
        );
    }

    @Transactional
    public void logout(SessionUser user) {
        Account account = accounts.findById(user.id())
            .orElseThrow(() -> new ResponseStatusException(HttpStatus.UNAUTHORIZED));
        if (user.deviceId() != null) {
            // Only this phone is signed out; the patient's other devices keep working (BN-05).
            refreshTokens.revokeDevice(account.id, user.deviceId());
            audit.record(account.id, account.id, "LOGOUT", "Đăng xuất trên một thiết bị", null, user.deviceId());
            return;
        }
        logoutEverywhere(user);
    }

    /** Signs out every device of the account, e.g. after a lost phone. */
    @Transactional
    public void logoutEverywhere(SessionUser user) {
        Account account = accounts.findById(user.id())
            .orElseThrow(() -> new ResponseStatusException(HttpStatus.UNAUTHORIZED));
        account.tokenVersion++;
        accounts.save(account);
        refreshTokens.revokeAll(account.id);
        audit.record(account.id, account.id, "LOGOUT", "Đã thu hồi các access token của tài khoản");
    }

    @Transactional(readOnly = true)
    public ApiDtos.UserView current(SessionUser user) {
        Account account = accounts.findById(user.id())
            .orElseThrow(() -> new ResponseStatusException(HttpStatus.UNAUTHORIZED));
        return view(account);
    }

    public static ApiDtos.UserView view(Account account) {
        return new ApiDtos.UserView(
            account.id,
            account.email,
            account.displayName,
            account.organization,
            account.role.name(),
            account.doctorApproved
        );
    }
}
