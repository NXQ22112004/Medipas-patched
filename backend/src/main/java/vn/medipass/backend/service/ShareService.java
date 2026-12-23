package vn.medipass.backend.service;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.SecureRandom;
import java.util.Arrays;
import java.util.Base64;
import java.util.HexFormat;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;
import vn.medipass.backend.api.ApiDtos;
import vn.medipass.backend.domain.Account;
import vn.medipass.backend.domain.DoctorNote;
import vn.medipass.backend.domain.HealthRecord;
import vn.medipass.backend.domain.Role;
import vn.medipass.backend.domain.ShareGrant;
import vn.medipass.backend.domain.ShareStatus;
import vn.medipass.backend.repo.AccountRepository;
import vn.medipass.backend.repo.DoctorNoteRepository;
import vn.medipass.backend.repo.HealthRecordRepository;
import vn.medipass.backend.repo.ShareRepository;
import vn.medipass.backend.security.SessionUser;

@Service
public class ShareService {
    private static final Set<String> ALLOWED_SCOPES = Set.of(
        "Dị ứng", "Thuốc đang dùng", "Bệnh nền", "Xét nghiệm 3 tháng gần nhất", "Lần khám gần đây"
    );
    private static final Set<Integer> ALLOWED_DURATIONS = Set.of(15, 30, 120, 1440);
    private static final long DOCTOR_HISTORY_MS = 24 * 60 * 60_000L;

    private final ShareRepository shares;
    private final AccountRepository accounts;
    private final HealthRecordRepository records;
    private final DoctorNoteRepository notes;
    private final AuditService audit;
    private final ClaimAttemptGuard claimGuard;
    private final SecureRandom random = new SecureRandom();

    public ShareService(
        ShareRepository shares,
        AccountRepository accounts,
        HealthRecordRepository records,
        DoctorNoteRepository notes,
        AuditService audit,
        ClaimAttemptGuard claimGuard
    ) {
        this.shares = shares;
        this.accounts = accounts;
        this.records = records;
        this.notes = notes;
        this.audit = audit;
        this.claimGuard = claimGuard;
    }

    @Transactional
    public ApiDtos.ShareCreated create(SessionUser patient, ApiDtos.CreateShareRequest request) {
        requireRole(patient, Role.PATIENT);
        if (!ALLOWED_DURATIONS.contains(request.durationMinutes()) || request.scopes().stream().anyMatch(s -> !ALLOWED_SCOPES.contains(s))) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Phạm vi hoặc thời hạn không hợp lệ");
        }
        long now = System.currentTimeMillis();
        // Only QR codes nobody has scanned yet are replaced. A doctor who is already waiting or already
        // reading keeps the session; the patient ends it explicitly with "Thu hồi" (BS-04).
        for (ShareGrant previous : shares.findByPatientIdOrderByCreatedAtEpochMsDesc(patient.id())) {
            if (previous.status == ShareStatus.QR_READY) {
                previous.status = ShareStatus.REVOKED;
                previous.closedAtEpochMs = now;
                previous.closeReason = "QR_CANCELLED";
                audit.record(patient.id(), patient.id(), "SHARE_SUPERSEDED", "Mã QR chưa quét bị hủy khi bệnh nhân tạo mã mới");
            }
        }
        shares.flush();

        byte[] bytes = new byte[32];
        random.nextBytes(bytes);
        String rawToken = Base64.getUrlEncoder().withoutPadding().encodeToString(bytes);

        ShareGrant grant = new ShareGrant();
        grant.id = UUID.randomUUID().toString();
        grant.tokenHash = sha256(rawToken);
        grant.patientId = patient.id();
        grant.scopesCsv = String.join("\n", request.scopes().stream().distinct().toList());
        grant.durationMinutes = request.durationMinutes();
        grant.allowNotes = request.allowNotes();
        grant.status = ShareStatus.QR_READY;
        grant.createdAtEpochMs = now;
        grant.qrExpiresAtEpochMs = now + 5 * 60_000L;
        shares.save(grant);
        audit.record(patient.id(), patient.id(), "SHARE_CREATED", "Tạo phiên chia sẻ gồm " + request.scopes().size() + " phạm vi");
        return new ApiDtos.ShareCreated(
            grant.id,
            rawToken,
            scopes(grant),
            grant.durationMinutes,
            grant.allowNotes,
            grant.createdAtEpochMs,
            grant.qrExpiresAtEpochMs,
            grant.status.name()
        );
    }

    @Transactional(noRollbackFor = ResponseStatusException.class)
    public ApiDtos.ClaimResponse claim(SessionUser doctor, ApiDtos.ClaimRequest request) {
        requireRole(doctor, Role.DOCTOR);
        Account account = accounts.findById(doctor.id()).orElseThrow(() -> new ResponseStatusException(HttpStatus.UNAUTHORIZED));
        if (!account.doctorApproved) {
            throw new ResponseStatusException(HttpStatus.FORBIDDEN, "Bác sĩ chưa được duyệt");
        }
        long now = System.currentTimeMillis();
        if (claimGuard.isBlocked(doctor.id(), now)) {
            throw new ResponseStatusException(HttpStatus.TOO_MANY_REQUESTS,
                "Nhập sai mã quá nhiều lần · vui lòng chờ 1 phút rồi thử lại");
        }
        String rawToken = request.token().trim();
        if (rawToken.startsWith("medipass:")) rawToken = rawToken.substring("medipass:".length()).trim();
        ShareGrant grant = shares.findLockedByTokenHash(sha256(rawToken)).orElse(null);
        if (grant == null || grant.status != ShareStatus.QR_READY || grant.qrExpiresAtEpochMs < now) {
            boolean limitReached = claimGuard.recordFailure(doctor.id(), now);
            audit.record(doctor.id(), doctor.id(), "QR_REJECTED", "Mã QR không hợp lệ, đã dùng hoặc hết hạn");
            if (limitReached) {
                // One alert for the whole burst instead of one per attempt (BS2-07).
                audit.record(doctor.id(), doctor.id(), "QR_RATE_LIMITED", "Nhập sai mã chia sẻ quá nhiều lần trong 1 phút");
            }
            throw new ResponseStatusException(HttpStatus.GONE, "Mã QR không hợp lệ hoặc đã hết hạn");
        }
        grant.doctorId = doctor.id();
        grant.consumedAtEpochMs = now;
        grant.status = ShareStatus.WAITING_FOR_PATIENT;
        shares.save(grant);
        audit.record(doctor.id(), grant.patientId, "SHARE_CLAIMED", "Bác sĩ yêu cầu quyền xem; chờ bệnh nhân xác nhận");
        return new ApiDtos.ClaimResponse(grant.id, grant.status.name(), now);
    }

    @Transactional
    public ApiDtos.ShareView pendingForPatient(SessionUser patient) {
        requireRole(patient, Role.PATIENT);
        return shares.findByPatientIdAndStatusOrderByCreatedAtEpochMsDesc(patient.id(), ShareStatus.WAITING_FOR_PATIENT)
            .stream().findFirst().map(this::view).orElse(null);
    }

    @Transactional
    public List<ApiDtos.ShareView> mine(SessionUser patient) {
        requireRole(patient, Role.PATIENT);
        normalizePatientShares(patient.id());
        return shares.findByPatientIdOrderByCreatedAtEpochMsDesc(patient.id()).stream().map(this::view).toList();
    }

    @Transactional
    public List<ApiDtos.ShareView> activeForDoctor(SessionUser doctor) {
        requireRole(doctor, Role.DOCTOR);
        List<ShareGrant> found = shares.findByDoctorIdAndStatusOrderByCreatedAtEpochMsDesc(doctor.id(), ShareStatus.ACTIVE);
        long now = System.currentTimeMillis();
        for (ShareGrant grant : found) {
            expireIfDue(grant, now);
        }
        shares.saveAll(found);
        return found.stream().filter(g -> g.status == ShareStatus.ACTIVE).map(g -> view(g, true)).toList();
    }

    /**
     * Every session this doctor took part in during the last 24 hours, newest first: waiting, active and
     * recently closed (with the reason). Lets the app restore "đang chờ bệnh nhân" after a restart and tell
     * the doctor whether the patient approved, declined or revoked (BS-03, BS-10).
     */
    @Transactional
    public List<ApiDtos.ShareView> doctorSessions(SessionUser doctor) {
        requireRole(doctor, Role.DOCTOR);
        long now = System.currentTimeMillis();
        List<ShareGrant> found = shares.findByDoctorIdAndCreatedAtEpochMsGreaterThanOrderByCreatedAtEpochMsDesc(
            doctor.id(), now - DOCTOR_HISTORY_MS);
        for (ShareGrant grant : found) {
            if (grant.status == ShareStatus.ACTIVE) expireIfDue(grant, now);
        }
        shares.saveAll(found);
        return found.stream().limit(50).map(g -> view(g, true)).toList();
    }

    private void expireIfDue(ShareGrant grant, long now) {
        if (grant.accessExpiresAtEpochMs == null || grant.accessExpiresAtEpochMs < now) {
            grant.status = ShareStatus.EXPIRED;
            grant.closedAtEpochMs = now;
            grant.closeReason = "EXPIRED";
            audit.record("system", grant.patientId, "SHARE_EXPIRED", "Phiên chia sẻ tự hết hạn");
        }
    }

    /** Ends every open session of a doctor whose account the admin rejected or disabled (BS-09). */
    @Transactional
    public int closeAllForDoctor(String doctorId) {
        List<ShareGrant> open = shares.findByDoctorIdAndStatusInOrderByCreatedAtEpochMsDesc(
            doctorId, List.of(ShareStatus.WAITING_FOR_PATIENT, ShareStatus.ACTIVE));
        long now = System.currentTimeMillis();
        for (ShareGrant grant : open) {
            grant.status = ShareStatus.REVOKED;
            grant.closedAtEpochMs = now;
            grant.closeReason = "DOCTOR_DISABLED";
            audit.record("system", grant.patientId, "SHARE_REVOKED", "Phiên bị đóng vì tài khoản bác sĩ bị vô hiệu hóa");
        }
        shares.saveAll(open);
        return open.size();
    }

    @Transactional
    public ApiDtos.DecisionResponse decide(SessionUser patient, String shareId, ApiDtos.DecisionRequest decision) {
        requireRole(patient, Role.PATIENT);
        ShareGrant grant = shares.findLockedById(shareId).orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND));
        requireOwner(patient, grant);
        if (grant.status != ShareStatus.WAITING_FOR_PATIENT) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "Yêu cầu không còn chờ xác nhận");
        }
        long now = System.currentTimeMillis();
        if (Boolean.TRUE.equals(decision.approved())) {
            grant.status = ShareStatus.ACTIVE;
            grant.accessExpiresAtEpochMs = now + grant.durationMinutes * 60_000L;
            audit.record(patient.id(), patient.id(), "SHARE_APPROVED", "Bệnh nhân cấp quyền có giới hạn");
        } else {
            grant.status = ShareStatus.REVOKED;
            grant.closedAtEpochMs = now;
            grant.closeReason = "DECLINED";
            audit.record(patient.id(), patient.id(), "SHARE_DECLINED", "Bệnh nhân từ chối yêu cầu truy cập");
        }
        shares.save(grant);
        return new ApiDtos.DecisionResponse(grant.id, grant.status.name(), grant.accessExpiresAtEpochMs);
    }

    @Transactional
    public ApiDtos.ShareView revoke(SessionUser patient, String shareId) {
        requireRole(patient, Role.PATIENT);
        ShareGrant grant = shares.findLockedById(shareId).orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND));
        requireOwner(patient, grant);
        if (grant.status == ShareStatus.ACTIVE || grant.status == ShareStatus.WAITING_FOR_PATIENT || grant.status == ShareStatus.QR_READY) {
            grant.closeReason = grant.status == ShareStatus.QR_READY ? "QR_CANCELLED" : "REVOKED_BY_PATIENT";
            grant.status = ShareStatus.REVOKED;
            grant.closedAtEpochMs = System.currentTimeMillis();
            shares.save(grant);
            audit.record(patient.id(), patient.id(), "SHARE_REVOKED", "Bệnh nhân thu hồi quyền truy cập");
        }
        return view(grant);
    }

    @Transactional(noRollbackFor = ResponseStatusException.class)
    public List<ApiDtos.HealthRecordView> sharedRecords(SessionUser doctor, String shareId) {
        requireRole(doctor, Role.DOCTOR);
        ShareGrant grant = shares.findById(shareId).orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND));
        requireDoctor(doctor, grant);
        requireApprovedDoctor(doctor);
        ensureActive(grant);
        List<HealthRecord> found = records.findByPatientIdAndScopeInOrderByRecordedAtEpochMsDesc(grant.patientId, scopes(grant));
        for (HealthRecord record : found) {
            audit.record(
                doctor.id(),
                grant.patientId,
                "HEALTH_RECORD_READ",
                "Bác sĩ xem một hồ sơ thuộc phạm vi " + record.scope,
                record.id
            );
        }
        return found.stream()
            .filter(record -> scopes(grant).contains(record.scope))
            .map(record -> new ApiDtos.HealthRecordView(record.id, record.scope, record.title, record.content, record.recordedAtEpochMs,
                record.facility, record.clinician, record.diagnosis, record.visitDateEpochMs))
            .toList();
    }

    @Transactional(noRollbackFor = ResponseStatusException.class)
    public ApiDtos.NoteView createNote(SessionUser doctor, String shareId, ApiDtos.CreateNoteRequest request) {
        requireRole(doctor, Role.DOCTOR);
        ShareGrant grant = shares.findById(shareId).orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND));
        requireDoctor(doctor, grant);
        requireApprovedDoctor(doctor);
        ensureActive(grant);
        if (!grant.allowNotes) throw new ResponseStatusException(HttpStatus.FORBIDDEN, "Phiên chỉ cấp quyền xem");
        String content = request.content().trim();
        if (content.isEmpty()) throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Nội dung ghi chú không được để trống");
        // A double tap or a retry after a slow network must not create the same note twice (BS-06).
        boolean duplicate = notes.findByShareIdAndDoctorIdAndStatus(grant.id, doctor.id(), "PENDING").stream()
            .anyMatch(existing -> content.equals(existing.content));
        if (duplicate) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "Ghi chú này đã được gửi và đang chờ bệnh nhân duyệt");
        }
        DoctorNote note = new DoctorNote();
        note.id = UUID.randomUUID().toString();
        note.shareId = grant.id;
        note.patientId = grant.patientId;
        note.doctorId = doctor.id();
        note.content = content;
        note.createdAtEpochMs = System.currentTimeMillis();
        notes.save(note);
        audit.record(doctor.id(), grant.patientId, "NOTE_SUBMITTED", "Bác sĩ gửi ghi chú chờ duyệt");
        return noteView(note);
    }

    /** The doctor's own notes with their review status, newest first (BS-06). */
    @Transactional(readOnly = true)
    public List<ApiDtos.NoteView> doctorNotes(SessionUser doctor) {
        requireRole(doctor, Role.DOCTOR);
        return notes.findTop50ByDoctorIdOrderByCreatedAtEpochMsDesc(doctor.id()).stream().map(this::noteView).toList();
    }

    @Transactional(readOnly = true)
    public List<ApiDtos.NoteView> pendingNotes(SessionUser patient) {
        requireRole(patient, Role.PATIENT);
        return notes.findByPatientIdAndStatusOrderByCreatedAtEpochMsDesc(patient.id(), "PENDING")
            .stream().map(this::noteView).toList();
    }

    @Transactional
    public ApiDtos.NoteView reviewNote(SessionUser patient, String noteId, ApiDtos.NoteReviewRequest request) {
        requireRole(patient, Role.PATIENT);
        DoctorNote note = notes.findLockedById(noteId).orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND));
        if (!note.patientId.equals(patient.id())) throw new ResponseStatusException(HttpStatus.FORBIDDEN);
        if (!"PENDING".equals(note.status)) throw new ResponseStatusException(HttpStatus.CONFLICT, "Ghi chú đã được xử lý");
        boolean approved = Boolean.TRUE.equals(request.approved());
        note.status = approved ? "APPROVED" : "REJECTED";
        note.reviewedAtEpochMs = System.currentTimeMillis();
        notes.save(note);
        if (approved) {
            HealthRecord record = new HealthRecord();
            record.id = UUID.randomUUID().toString();
            record.patientId = patient.id();
            record.scope = "Lần khám gần đây";
            record.title = "Ghi chú bác sĩ";
            record.content = note.content;
            record.recordedAtEpochMs = note.reviewedAtEpochMs;
            // Keep who wrote it and when, so the record still says which doctor it came from (BS-07).
            Account author = accounts.findById(note.doctorId).orElse(null);
            if (author != null) {
                record.clinician = author.displayName;
                record.facility = author.organization;
            }
            record.visitDateEpochMs = note.createdAtEpochMs;
            records.save(record);
        }
        audit.record(patient.id(), patient.id(), approved ? "NOTE_APPROVED" : "NOTE_REJECTED", "Bệnh nhân đã xử lý ghi chú bác sĩ");
        return noteView(note);
    }

    @Transactional(readOnly = true)
    public ApiDtos.ShareView findView(String shareId, SessionUser user) {
        ShareGrant grant = shares.findById(shareId).orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND));
        if (user.role() == Role.PATIENT) requireOwner(user, grant);
        else if (user.role() == Role.DOCTOR) {
            requireDoctor(user, grant);
            return view(grant, true);
        }
        else throw new ResponseStatusException(HttpStatus.FORBIDDEN);
        return view(grant);
    }

    private void normalizePatientShares(String patientId) {
        long now = System.currentTimeMillis();
        List<ShareGrant> all = shares.findByPatientIdOrderByCreatedAtEpochMsDesc(patientId);
        for (ShareGrant grant : all) {
            if (grant.status == ShareStatus.QR_READY && grant.qrExpiresAtEpochMs < now) {
                grant.status = ShareStatus.QR_EXPIRED;
            } else if (grant.status == ShareStatus.ACTIVE && grant.accessExpiresAtEpochMs != null && grant.accessExpiresAtEpochMs < now) {
                grant.status = ShareStatus.EXPIRED;
                grant.closedAtEpochMs = now;
                grant.closeReason = "EXPIRED";
                audit.record("system", patientId, "SHARE_EXPIRED", "Phiên chia sẻ tự hết hạn");
            }
        }
        shares.saveAll(all);
    }

    private void ensureActive(ShareGrant grant) {
        if (grant.status != ShareStatus.ACTIVE) throw new ResponseStatusException(HttpStatus.FORBIDDEN, "Phiên không còn hiệu lực");
        if (grant.accessExpiresAtEpochMs == null || grant.accessExpiresAtEpochMs < System.currentTimeMillis()) {
            grant.status = ShareStatus.EXPIRED;
            grant.closedAtEpochMs = System.currentTimeMillis();
            grant.closeReason = "EXPIRED";
            shares.save(grant);
            audit.record("system", grant.patientId, "SHARE_EXPIRED", "Phiên chia sẻ tự hết hạn");
            throw new ResponseStatusException(HttpStatus.FORBIDDEN, "Phiên đã hết hạn");
        }
    }

    private ApiDtos.ShareView view(ShareGrant grant) {
        return view(grant, false);
    }

    /** forDoctor: the patient's name is only revealed once the patient has approved the request (BS-12). */
    private ApiDtos.ShareView view(ShareGrant grant, boolean forDoctor) {
        Account patient = accounts.findById(grant.patientId).orElse(null);
        Account doctor = grant.doctorId == null ? null : accounts.findById(grant.doctorId).orElse(null);
        boolean patientApproved = grant.accessExpiresAtEpochMs != null;
        String patientName = patient == null || (forDoctor && !patientApproved) ? "" : patient.displayName;
        return new ApiDtos.ShareView(
            grant.id, scopes(grant), grant.durationMinutes, grant.allowNotes,
            grant.createdAtEpochMs, grant.qrExpiresAtEpochMs, grant.accessExpiresAtEpochMs,
            grant.status.name(), patientName,
            doctor == null ? "" : doctor.displayName, doctor == null ? "" : doctor.organization,
            grant.closeReason
        );
    }

    private ApiDtos.NoteView noteView(DoctorNote note) {
        Account doctor = accounts.findById(note.doctorId).orElse(null);
        Account patient = accounts.findById(note.patientId).orElse(null);
        return new ApiDtos.NoteView(
            note.id, note.shareId, doctor == null ? "" : doctor.displayName,
            note.content, note.status, note.createdAtEpochMs,
            patient == null ? "" : patient.displayName, note.reviewedAtEpochMs
        );
    }

    private static List<String> scopes(ShareGrant grant) {
        return Arrays.stream(grant.scopesCsv.split("\n")).filter(value -> !value.isBlank()).toList();
    }

    private static String sha256(String token) {
        try {
            return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(token.getBytes(StandardCharsets.UTF_8)));
        } catch (Exception exception) {
            throw new IllegalStateException("SHA-256 is unavailable", exception);
        }
    }

    private static void requireRole(SessionUser user, Role role) {
        if (user.role() != role) throw new ResponseStatusException(HttpStatus.FORBIDDEN, "Vai trò không được phép");
    }

    private static void requireOwner(SessionUser user, ShareGrant grant) {
        if (!grant.patientId.equals(user.id())) throw new ResponseStatusException(HttpStatus.FORBIDDEN, "Không có quyền với phiên này");
    }

    private void requireApprovedDoctor(SessionUser doctor) {
        Account account = accounts.findById(doctor.id()).orElseThrow(() -> new ResponseStatusException(HttpStatus.UNAUTHORIZED));
        if (!account.doctorApproved || !account.enabled) {
            throw new ResponseStatusException(HttpStatus.FORBIDDEN, "Tài khoản bác sĩ không còn được duyệt");
        }
    }

    private static void requireDoctor(SessionUser user, ShareGrant grant) {
        if (!user.id().equals(grant.doctorId)) throw new ResponseStatusException(HttpStatus.FORBIDDEN, "Phiên này thuộc bác sĩ khác");
    }
}
