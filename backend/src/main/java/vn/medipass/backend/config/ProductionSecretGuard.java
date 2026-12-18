package vn.medipass.backend.config;

import java.nio.charset.StandardCharsets;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Profile;
import org.springframework.stereotype.Component;

@Component
@Profile("prod")
public class ProductionSecretGuard {
    public ProductionSecretGuard(@Value("${MEDIPASS_RECORD_KEY}") String recordKey) {
        if (recordKey.getBytes(StandardCharsets.UTF_8).length < 32) {
            throw new IllegalStateException("MEDIPASS_RECORD_KEY must be at least 32 bytes");
        }
    }
}
