package vn.medipass.backend.service;

import java.security.SecureRandom;
import java.util.Locale;
import java.util.UUID;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpStatus;
import org.springframework.mail.SimpleMailMessage;
import org.springframework.mail.javamail.JavaMailSender;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;
import vn.medipass.backend.api.ApiDtos;
import vn.medipass.backend.domain.Account;
import vn.medipass.backend.domain.EmailOtpChallenge;
import vn.medipass.backend.domain.Role;
import vn.medipass.backend.repo.AccountRepository;
import vn.medipass.backend.repo.EmailOtpChallengeRepository;

@Service
public class RegistrationService {
    private static final long OTP_LIFETIME_MS = 10 * 60_000L;
    private static final long RESEND_DELAY_MS = 60_000L;
    private static final int MAX_ATTEMPTS = 5;
    private final EmailOtpChallengeRepository challenges;
    private final AccountRepository accounts;
    private final PasswordEncoder passwords;
    private final JavaMailSender mail;
    private final AuditService audit;
    private final SecureRandom random = new SecureRandom();
    private final String from;

    public RegistrationService(EmailOtpChallengeRepository challenges, AccountRepository accounts,
                               PasswordEncoder passwords, JavaMailSender mail, AuditService audit,
                               @Value("${app.mail.from:noreply@localhost}") String from) {
        this.challenges = challenges;
        this.accounts = accounts;
        this.passwords = passwords;
        this.mail = mail;
        this.audit = audit;
        this.from = from;
    }

    @Transactional(noRollbackFor = ResponseStatusException.class)
    public void sendOtp(ApiDtos.SendOtpRequest request) {
        String email = normalize(request.email());
        if (accounts.findByEmailIgnoreCase(email).isPresent()) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "Email đã được sử dụng");
        }
        long now = System.currentTimeMillis();
        EmailOtpChallenge challenge = challenges.findById(email).orElseGet(EmailOtpChallenge::new);
        if (challenge.lastSentAtEpochMs > now - RESEND_DELAY_MS) {
            throw new ResponseStatusException(HttpStatus.TOO_MANY_REQUESTS, "Vui lòng chờ trước khi yêu cầu mã mới");
        }
        int code = 100000 + random.nextInt(900000);
        challenge.email = email;
        challenge.codeHash = passwords.encode(Integer.toString(code));
        challenge.expiresAtEpochMs = now + OTP_LIFETIME_MS;
        challenge.lastSentAtEpochMs = now;
        challenge.attempts = 0;
        challenges.save(challenge);
        SimpleMailMessage message = new SimpleMailMessage();
        message.setFrom(from);
        message.setTo(email);
        message.setSubject("Mã xác minh MediPass");
        message.setText("Mã xác minh của bạn là " + code + ". Mã hết hạn sau 10 phút.");
        try {
            mail.send(message);
        } catch (RuntimeException exception) {
            challenges.delete(challenge);
            throw new ResponseStatusException(HttpStatus.SERVICE_UNAVAILABLE, "Không gửi được email xác minh");
        }
    }

    @Transactional(noRollbackFor = ResponseStatusException.class)
    public ApiDtos.UserView register(ApiDtos.RegisterRequest request) {
        String email = normalize(request.email());
        if (accounts.findByEmailIgnoreCase(email).isPresent()) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "Email đã được sử dụng");
        }
        EmailOtpChallenge challenge = challenges.findById(email)
            .orElseThrow(() -> new ResponseStatusException(HttpStatus.BAD_REQUEST, "Hãy yêu cầu mã OTP trước"));
        if (challenge.expiresAtEpochMs < System.currentTimeMillis() || challenge.attempts >= MAX_ATTEMPTS) {
            challenges.delete(challenge);
            throw new ResponseStatusException(HttpStatus.GONE, "Mã OTP đã hết hạn");
        }
        if (!passwords.matches(request.code(), challenge.codeHash)) {
            challenge.attempts++;
            if (challenge.attempts >= MAX_ATTEMPTS) challenges.delete(challenge);
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Mã OTP không đúng");
        }
        Role role;
        try {
            role = Role.valueOf(request.role().toUpperCase(Locale.ROOT));
        } catch (RuntimeException exception) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Vai trò không hợp lệ");
        }
        if (role == Role.ADMIN) throw new ResponseStatusException(HttpStatus.FORBIDDEN, "Không thể tự đăng ký admin");
        Account account = new Account();
        account.id = UUID.randomUUID().toString();
        account.email = email;
        account.passwordHash = passwords.encode(request.password());
        account.displayName = request.displayName().trim();
        account.organization = request.organization() == null || request.organization().isBlank() ? null : request.organization().trim();
        account.role = role;
        account.enabled = true;
        account.doctorApproved = role != Role.DOCTOR;
        account.failedLoginAttempts = 0;
        accounts.save(account);
        challenges.delete(challenge);
        audit.record(account.id, account.id, "ACCOUNT_REGISTERED", "Tạo tài khoản sau khi xác minh email");
        return AuthService.view(account);
    }

    private static String normalize(String email) {
        return email.trim().toLowerCase(Locale.ROOT);
    }
}
