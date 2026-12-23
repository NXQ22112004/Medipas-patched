package vn.medipass.backend.api;

import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import java.util.List;

public final class ApiDtos {
    private ApiDtos() {}

    public record LoginRequest(
        @NotBlank @Email @Size(max = 190) String email,
        @NotBlank @Size(max = 128) String password
    ) {}

    public record SendOtpRequest(@NotBlank @Email @Size(max = 190) String email) {}
    public record RegisterRequest(
        @NotBlank @Email @Size(max = 190) String email,
        @NotBlank @Size(min = 6, max = 6) String code,
        @NotBlank @Size(max = 120) String displayName,
        @NotBlank @Size(min = 10, max = 128) String password,
        @NotBlank @Size(max = 16) String role,
        @Size(max = 160) String organization
    ) {}

    public record UserView(String id, String email, String displayName, String organization, String role, boolean doctorApproved) {}
    public record LoginResponse(
        String accessToken, String tokenType, long expiresAtEpochMs,
        String refreshToken, long refreshExpiresAtEpochMs, UserView user
    ) {}
    public record RefreshRequest(@NotBlank @Size(max = 100) String refreshToken) {}
    public record RefreshResponse(
        String accessToken, String tokenType, long expiresAtEpochMs,
        String refreshToken, long refreshExpiresAtEpochMs
    ) {}

    public record CreateShareRequest(
        @NotEmpty List<@NotBlank @Size(max = 80) String> scopes,
        @Min(15) @Max(1440) int durationMinutes,
        boolean allowNotes
    ) {}

    public record ShareCreated(
        String id,
        String token,
        List<String> scopes,
        int durationMinutes,
        boolean allowNotes,
        long createdAtEpochMs,
        long qrExpiresAtEpochMs,
        String status
    ) {}

    public record ShareView(
        String id,
        List<String> scopes,
        int durationMinutes,
        boolean allowNotes,
        long createdAtEpochMs,
        long qrExpiresAtEpochMs,
        Long accessExpiresAtEpochMs,
        String status,
        String patientName,
        String doctorName,
        String doctorOrganization,
        String closeReason
    ) {}

    public record ClaimRequest(@NotBlank @Size(max = 100) String token) {}
    public record ClaimResponse(String shareId, String status, long claimedAtEpochMs) {}
    public record DecisionRequest(@NotNull Boolean approved) {}
    public record DecisionResponse(String shareId, String status, Long accessExpiresAtEpochMs) {}
    public record HealthRecordView(String id, String scope, String title, String content, long recordedAtEpochMs,
                                   String facility, String clinician, String diagnosis, Long visitDateEpochMs) {
        public HealthRecordView(String id, String scope, String title, String content, long recordedAtEpochMs) {
            this(id, scope, title, content, recordedAtEpochMs, null, null, null, null);
        }
    }
    public record CreateHealthRecordRequest(
        @NotBlank @Size(max = 80) String scope,
        @NotBlank @Size(max = 160) String title,
        @NotBlank @Size(max = 3000) String content,
        @Size(max = 250) String facility,
        @Size(max = 120) String clinician,
        @Size(max = 1500) String diagnosis,
        Long visitDateEpochMs
    ) {
        public CreateHealthRecordRequest(String scope, String title, String content) {
            this(scope, title, content, null, null, null, null);
        }
    }

    public record CreateNoteRequest(@NotBlank @Size(max = 3000) String content) {}
    public record NoteReviewRequest(@NotNull Boolean approved) {}
    public record NoteView(String id, String shareId, String doctorName, String content, String status, long createdAtEpochMs,
                           String patientName, Long reviewedAtEpochMs) {}

    public record AuditView(
        Long id,
        String actor,
        String action,
        String detail,
        String device,
        String deviceInfo,
        String resourceId,
        long occurredAtEpochMs,
        String previousHash,
        String hash
    ) {}

    /** status: PENDING (chờ duyệt), APPROVED (đang hoạt động) or DISABLED (bị từ chối / thu hồi). */
    public record DoctorReviewView(String id, String email, String displayName, String organization, boolean doctorApproved, String status) {}
    public record DoctorDecisionRequest(@NotNull Boolean approved) {}
    public record IntegrityResponse(boolean valid, Long brokenAtEventId, long checkedEvents, String summary) {}
    /** [label] is the Vietnamese name of the event; the account and device say who and where (AD-04). */
    public record SecurityAlertView(String action, String detail, long occurredAtEpochMs,
                                    String label, String accountEmail, String accountName, String device) {}
    public record AccountAdminView(String id, String email, String displayName, String role, String status,
                                   Long lockedUntilEpochMs) {}
    public record ErrorResponse(String code, String message) {}
}
