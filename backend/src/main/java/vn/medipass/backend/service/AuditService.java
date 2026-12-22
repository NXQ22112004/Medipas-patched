package vn.medipass.backend.service;

import jakarta.servlet.http.HttpServletRequest;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.util.HexFormat;
import java.util.List;
import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.TransactionDefinition;
import org.springframework.transaction.support.TransactionTemplate;
import org.springframework.web.context.request.RequestContextHolder;
import org.springframework.web.context.request.ServletRequestAttributes;
import vn.medipass.backend.api.ApiDtos;
import vn.medipass.backend.domain.AuditEvent;
import vn.medipass.backend.repo.AuditRepository;

@Service
public class AuditService {
    private static final String GENESIS = "0".repeat(64);
    private final AuditRepository events;
    private final byte[] key;

    private static final Object CHAIN_LOCK = new Object();
    private final TransactionTemplate newTx;

    public AuditService(AuditRepository events, @Value("${app.security.audit-secret}") String key, PlatformTransactionManager txm) {
        this.events = events;
        this.newTx = new TransactionTemplate(txm);
        this.newTx.setPropagationBehavior(TransactionDefinition.PROPAGATION_REQUIRES_NEW);
        this.key = key.getBytes(StandardCharsets.UTF_8);
        if (this.key.length < 32) {
            throw new IllegalStateException("Audit HMAC key must be at least 32 bytes");
        }
    }

    public AuditEvent record(String actorId, String patientId, String action, String detail) {
        return record(actorId, patientId, action, detail, null, requestDeviceId(), requestDeviceInfo());
    }

    public AuditEvent record(String actorId, String patientId, String action, String detail, String resourceId) {
        return record(actorId, patientId, action, detail, resourceId, requestDeviceId(), requestDeviceInfo());
    }

    public AuditEvent record(
        String actorId,
        String patientId,
        String action,
        String detail,
        String resourceId,
        String deviceId
    ) {
        return record(actorId, patientId, action, detail, resourceId, deviceId, requestDeviceInfo());
    }

    public AuditEvent record(
        String actorId,
        String patientId,
        String action,
        String detail,
        String resourceId,
        String deviceId,
        String deviceInfo
    ) {
        synchronized (CHAIN_LOCK) {
            return newTx.execute(status -> {
        AuditEvent previous = events.findTopByOrderByIdDesc().orElse(null);
        AuditEvent entry = new AuditEvent();
        entry.actorId = safe(actorId);
        entry.subjectPatientId = safe(patientId);
        entry.action = safe(action);
        entry.detail = safe(detail);
        entry.device = safeDeviceId(deviceId);
        entry.deviceInfo = safeDeviceInfo(deviceInfo);
        entry.resourceId = safe(resourceId);
        entry.schemaVersion = 3;
        entry.occurredAtEpochMs = System.currentTimeMillis();
        entry.previousHash = previous == null ? GENESIS : previous.hash;
        entry.hash = hash(canonicalV3(entry, entry.previousHash));
        return events.save(entry);
            });
        }
    }

    @Transactional(readOnly = true)
    public ApiDtos.IntegrityResponse verify() {
        List<AuditEvent> all = events.findAllByOrderByIdAsc();
        String previousHash = GENESIS;
        for (AuditEvent event : all) {
            String expected = event.schemaVersion >= 3
                ? hash(canonicalV3(event, previousHash))
                : event.schemaVersion >= 2
                    ? hash(canonicalV2(event, previousHash))
                    : hash(canonicalV1(event, previousHash));
            if (!previousHash.equals(event.previousHash) || !MessageDigest.isEqual(
                expected.getBytes(StandardCharsets.US_ASCII),
                event.hash.getBytes(StandardCharsets.US_ASCII)
            )) {
                return new ApiDtos.IntegrityResponse(false, event.id, all.size(), "Chuỗi HMAC không hợp lệ");
            }
            previousHash = event.hash;
        }
        return new ApiDtos.IntegrityResponse(true, null, all.size(), "Chuỗi HMAC hợp lệ");
    }

    @Transactional(readOnly = true)
    public List<AuditEvent> patientEvents(String patientId) {
        return events.findBySubjectPatientIdOrderByIdDesc(patientId);
    }

    @Transactional(readOnly = true)
    public List<AuditEvent> actorEvents(String actorId) {
        return events.findByActorIdOrderByIdDesc(actorId);
    }

    @Transactional(readOnly = true)
    /** Vietnamese names of audit actions, for the admin screens. */
    public static String label(String action) {
        return switch (action == null ? "" : action) {
            case "LOGIN_FAILED" -> "Đăng nhập sai";
            case "ACCOUNT_LOCKED" -> "Tài khoản bị khóa tạm thời";
            case "ACCOUNT_UNLOCKED" -> "Admin mở khóa tài khoản";
            case "QR_REJECTED" -> "Mã chia sẻ không hợp lệ";
            case "QR_RATE_LIMITED" -> "Nhập sai mã chia sẻ quá nhiều lần";
            case "DOCTOR_REJECTED" -> "Từ chối / thu hồi tài khoản bác sĩ";
            case "REFRESH_TOKEN_REUSE" -> "Phiên đăng nhập bị dùng lại bất thường";
            default -> action;
        };
    }

    public List<AuditEvent> securityAlerts() {
        return events.findByActionInOrderByIdDesc(List.of("LOGIN_FAILED", "QR_REJECTED", "QR_RATE_LIMITED", "ACCOUNT_LOCKED", "DOCTOR_REJECTED", "REFRESH_TOKEN_REUSE"));
    }

    private String hash(String canonical) {
        try {
            Mac mac = Mac.getInstance("HmacSHA256");
            mac.init(new SecretKeySpec(key, "HmacSHA256"));
            return HexFormat.of().formatHex(mac.doFinal(canonical.getBytes(StandardCharsets.UTF_8)));
        } catch (Exception exception) {
            throw new IllegalStateException("Unable to sign audit event", exception);
        }
    }

    private static String canonicalV1(AuditEvent event, String previousHash) {
        return String.join("\n",
            safe(event.actorId),
            safe(event.subjectPatientId),
            safe(event.action),
            safe(event.detail),
            safe(event.device),
            Long.toString(event.occurredAtEpochMs),
            safe(previousHash)
        );
    }

    private static String canonicalV2(AuditEvent event, String previousHash) {
        return String.join("\n",
            "2",
            safe(event.actorId),
            safe(event.subjectPatientId),
            safe(event.action),
            safe(event.detail),
            safeDeviceId(event.device),
            Long.toString(event.occurredAtEpochMs),
            safe(previousHash),
            safe(event.resourceId)
        );
    }

    private static String canonicalV3(AuditEvent event, String previousHash) {
        return String.join("\n",
            "3",
            safe(event.actorId),
            safe(event.subjectPatientId),
            safe(event.action),
            safe(event.detail),
            safeDeviceId(event.device),
            Long.toString(event.occurredAtEpochMs),
            safe(previousHash),
            safe(event.resourceId),
            safeDeviceInfo(event.deviceInfo)
        );
    }

    private static String requestDeviceId() {
        var attributes = RequestContextHolder.getRequestAttributes();
        if (attributes instanceof ServletRequestAttributes servletAttributes) {
            HttpServletRequest request = servletAttributes.getRequest();
            return safeDeviceId(request.getHeader("X-MediPass-Device-Id"));
        }
        return "server";
    }

    private static String requestDeviceInfo() {
        var attributes = RequestContextHolder.getRequestAttributes();
        if (attributes instanceof ServletRequestAttributes servletAttributes) {
            HttpServletRequest request = servletAttributes.getRequest();
            return safeDeviceInfo(request.getHeader("X-MediPass-Device-Info"));
        }
        return "server";
    }

    private static String safeDeviceId(String value) {
        if (value == null) return "server";
        String candidate = value.trim();
        return candidate.matches("[A-Za-z0-9._-]{16,64}") ? candidate : "unknown";
    }

    private static String safeDeviceInfo(String value) {
        if (value == null || value.isBlank()) return "unknown";
        String candidate = value
            .replaceAll("[\\p{Cntrl}]", " ")
            .replaceAll("[^\\p{L}\\p{N} ._()+/-]", " ")
            .replaceAll("\\s{2,}", " ")
            .trim();
        if (candidate.isEmpty()) return "unknown";
        return candidate.substring(0, Math.min(candidate.length(), 160));
    }

    private static String safe(String value) {
        return value == null ? "" : value.replace("\n", " ").replace("\r", " ");
    }
}
