package vn.medipass.backend.security;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.util.Base64;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;
import vn.medipass.backend.domain.Account;

@Service
public class JwtService {
    private static final String HEADER = Base64.getUrlEncoder().withoutPadding()
        .encodeToString("{\"alg\":\"HS256\",\"typ\":\"JWT\"}".getBytes(StandardCharsets.UTF_8));
    private static final Pattern SUBJECT = Pattern.compile("\"sub\":\"([^\"]+)\"");
    private static final Pattern EXPIRY = Pattern.compile("\"exp\":([0-9]+)");
    private static final Pattern VERSION = Pattern.compile("\"ver\":([0-9]+)");
    private static final Pattern ISSUED_MS = Pattern.compile("\"iatms\":([0-9]+)");
    private static final Pattern DEVICE = Pattern.compile("\"dev\":\"([A-Za-z0-9._-]{1,64})\"");
    private static final long TOKEN_LIFETIME_MS;

    static {
        TOKEN_LIFETIME_MS = 15 * 60_000L;
    }

    private final byte[] secret;

    public JwtService(@Value("${app.security.jwt-secret}") String secret) {
        if (secret == null || secret.isBlank()) {
            // Local demo without MEDIPASS_JWT_SECRET: use a random per-start key instead of a public one.
            // Users simply log in again after a restart.
            byte[] random = new byte[32];
            new java.security.SecureRandom().nextBytes(random);
            this.secret = random;
            org.slf4j.LoggerFactory.getLogger(JwtService.class)
                .warn("MEDIPASS_JWT_SECRET is not set: using a random JWT key for this run");
            return;
        }
        this.secret = secret.getBytes(StandardCharsets.UTF_8);
        if (this.secret.length < 32) {
            throw new IllegalStateException("JWT secret must be at least 32 bytes");
        }
    }

    public IssuedToken issue(Account account) {
        return issue(account, null);
    }

    /** The token names the app install it was issued to, so logging out one phone does not log out the others. */
    public IssuedToken issue(Account account, String deviceId) {
        long issuedAt = System.currentTimeMillis();
        long expiresAt = issuedAt + TOKEN_LIFETIME_MS;
        String role = account.role.name();
        String device = deviceId == null ? "" : ",\"dev\":\"" + deviceId + "\",\"iatms\":" + issuedAt;
        String payloadJson = "{\"sub\":\"" + account.id + "\",\"role\":\"" + role + "\",\"exp\":" + (expiresAt / 1000L) + ",\"ver\":" + account.tokenVersion + device + "}";
        String payload = Base64.getUrlEncoder().withoutPadding()
            .encodeToString(payloadJson.getBytes(StandardCharsets.UTF_8));
        String unsigned = HEADER + "." + payload;
        return new IssuedToken(unsigned + "." + sign(unsigned), expiresAt);
    }

    public TokenClaims verify(String token) {
        try {
            String[] parts = token.split("\\.", -1);
            if (parts.length != 3 || !HEADER.equals(parts[0])) {
                throw new InvalidTokenException();
            }
            String unsigned = parts[0] + "." + parts[1];
            byte[] expected = Base64.getUrlDecoder().decode(sign(unsigned));
            byte[] actual = Base64.getUrlDecoder().decode(parts[2]);
            if (!MessageDigest.isEqual(expected, actual)) {
                throw new InvalidTokenException();
            }
            String json = new String(Base64.getUrlDecoder().decode(parts[1]), StandardCharsets.UTF_8);
            String subject = capture(SUBJECT, json);
            String role = capture(Pattern.compile("\"role\":\"([^\"]+)\""), json);
            long expirySeconds = Long.parseLong(capture(EXPIRY, json));
            int version = Integer.parseInt(capture(VERSION, json));
            if (subject.isBlank() || expirySeconds * 1000L <= System.currentTimeMillis()) {
                throw new InvalidTokenException();
            }
            Matcher device = DEVICE.matcher(json);
            Matcher issued = ISSUED_MS.matcher(json);
            return new TokenClaims(subject, role, version, device.find() ? device.group(1) : null,
                issued.find() ? Long.parseLong(issued.group(1)) : 0L);
        } catch (InvalidTokenException exception) {
            throw exception;
        } catch (Exception exception) {
            throw new InvalidTokenException();
        }
    }

    private static String capture(Pattern pattern, String input) {
        Matcher matcher = pattern.matcher(input);
        if (!matcher.find()) throw new InvalidTokenException();
        return matcher.group(1);
    }

    private String sign(String input) {
        try {
            Mac mac = Mac.getInstance("HmacSHA256");
            mac.init(new SecretKeySpec(secret, "HmacSHA256"));
            return Base64.getUrlEncoder().withoutPadding()
                .encodeToString(mac.doFinal(input.getBytes(StandardCharsets.US_ASCII)));
        } catch (Exception exception) {
            throw new IllegalStateException("Unable to sign access token", exception);
        }
    }

    public record IssuedToken(String value, long expiresAtEpochMs) {}
    public record TokenClaims(String subject, String role, int version, String deviceId, long issuedAtEpochMs) {}

    public static final class InvalidTokenException extends RuntimeException {
        public InvalidTokenException() { super("Invalid or expired token"); }
    }
}
