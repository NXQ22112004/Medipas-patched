package vn.medipass.backend.service;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.util.ArrayList;
import java.util.HexFormat;
import java.util.List;
import java.util.Optional;
import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;
import org.junit.jupiter.api.Test;
import vn.medipass.backend.domain.AuditEvent;
import vn.medipass.backend.repo.AuditRepository;

class AuditServiceTest {
    private static final String KEY = "test-audit-secret-with-at-least-32-bytes";

    @Test
    void verifiesLegacyChainThenSignsDeviceAndRecordForNewReads() throws Exception {
        AuditRepository repository = mock(AuditRepository.class);
        List<AuditEvent> stored = new ArrayList<>();
        AuditEvent legacy = legacyEvent();
        stored.add(legacy);

        when(repository.findTopByOrderByIdDesc()).thenAnswer(invocation ->
            stored.isEmpty() ? Optional.empty() : Optional.of(stored.get(stored.size() - 1))
        );
        when(repository.save(any(AuditEvent.class))).thenAnswer(invocation -> {
            AuditEvent value = invocation.getArgument(0);
            value.id = (long) stored.size() + 1;
            stored.add(value);
            return value;
        });
        when(repository.findAllByOrderByIdAsc()).thenAnswer(invocation -> List.copyOf(stored));

        AuditService service = new AuditService(repository, KEY, new org.springframework.transaction.PlatformTransactionManager() {
            public org.springframework.transaction.TransactionStatus getTransaction(org.springframework.transaction.TransactionDefinition d) { return new org.springframework.transaction.support.SimpleTransactionStatus(); }
            public void commit(org.springframework.transaction.TransactionStatus s) {}
            public void rollback(org.springframework.transaction.TransactionStatus s) {}
        });
        assertTrue(service.verify().valid());

        AuditEvent read = service.record(
            "doctor-1",
            "patient-1",
            "HEALTH_RECORD_READ",
            "Bác sĩ xem một hồ sơ thuộc phạm vi Dị ứng",
            "record-42",
            "install-1234567890",
            "Samsung Galaxy S24 / Android 16 (API 36)"
        );
        assertTrue(service.verify().valid());
        assertTrue(read.schemaVersion == 3);
        assertTrue(read.device.equals("install-1234567890"));
        assertTrue(read.deviceInfo.equals("Samsung Galaxy S24 / Android 16 (API 36)"));
        assertTrue(read.resourceId.equals("record-42"));

        read.deviceInfo = "tampered device";
        assertFalse(service.verify().valid());
    }

    private static AuditEvent legacyEvent() throws Exception {
        AuditEvent event = new AuditEvent();
        event.id = 1L;
        event.actorId = "doctor-1";
        event.subjectPatientId = "patient-1";
        event.action = "HEALTH_RECORDS_READ";
        event.detail = "Đã mở 1 hồ sơ trong phạm vi được duyệt";
        event.device = "MediPass API";
        event.occurredAtEpochMs = 1_700_000_000_000L;
        event.previousHash = "0".repeat(64);
        event.schemaVersion = 1;
        event.hash = hmac(String.join("\n",
            event.actorId,
            event.subjectPatientId,
            event.action,
            event.detail,
            event.device,
            Long.toString(event.occurredAtEpochMs),
            event.previousHash
        ));
        return event;
    }

    private static String hmac(String value) throws Exception {
        Mac mac = Mac.getInstance("HmacSHA256");
        mac.init(new SecretKeySpec(KEY.getBytes(StandardCharsets.UTF_8), "HmacSHA256"));
        return HexFormat.of().formatHex(mac.doFinal(value.getBytes(StandardCharsets.UTF_8)));
    }
}
