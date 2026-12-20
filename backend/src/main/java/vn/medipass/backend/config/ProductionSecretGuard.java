package vn.medipass.backend.config;

import java.nio.charset.StandardCharsets;
import java.util.Map;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Profile;
import org.springframework.stereotype.Component;

@Component
@Profile("prod")
public class ProductionSecretGuard {
    public ProductionSecretGuard(
        @Value("${MEDIPASS_RECORD_KEY}") String recordKey,
        @Value("${app.security.jwt-secret}") String jwtSecret,
        @Value("${app.security.audit-secret}") String auditSecret
    ) {
        Map<String, String> secrets = Map.of(
            "MEDIPASS_RECORD_KEY", recordKey,
            "MEDIPASS_JWT_SECRET", jwtSecret,
            "MEDIPASS_AUDIT_SECRET", auditSecret
        );
        secrets.forEach((name, value) -> {
            if (value == null || value.getBytes(StandardCharsets.UTF_8).length < 32) {
                throw new IllegalStateException(name + " must be at least 32 bytes");
            }
            if (value.contains("local-demo")) {
                throw new IllegalStateException(name + " still uses the public demo value");
            }
        });
        if (recordKey.equals(jwtSecret) || recordKey.equals(auditSecret) || jwtSecret.equals(auditSecret)) {
            throw new IllegalStateException("MediPass secrets must all be different");
        }
    }
}
