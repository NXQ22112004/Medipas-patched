package vn.medipass.backend.controller;

import java.util.List;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;
import vn.medipass.backend.api.ApiDtos;
import vn.medipass.backend.domain.Account;
import vn.medipass.backend.domain.Role;
import vn.medipass.backend.repo.AccountRepository;
import vn.medipass.backend.security.RequestUser;
import vn.medipass.backend.service.AuditService;

@RestController
@RequestMapping("/api/admin")
@PreAuthorize("hasRole('ADMIN')")
public class AdminController {
    private final AccountRepository accounts;
    private final RequestUser requestUser;
    private final AuditService audit;
    private final vn.medipass.backend.service.RefreshTokenService refreshTokens;
    private final vn.medipass.backend.service.ShareService shares;

    public AdminController(AccountRepository accounts, RequestUser requestUser, AuditService audit,
                           vn.medipass.backend.service.RefreshTokenService refreshTokens,
                           vn.medipass.backend.service.ShareService shares) {
        this.accounts = accounts;
        this.requestUser = requestUser;
        this.audit = audit;
        this.refreshTokens = refreshTokens;
        this.shares = shares;
    }

    /** Every doctor account with its status, so a wrong rejection can be undone and an approval withdrawn (BS-09). */
    @GetMapping("/doctors")
    public List<ApiDtos.DoctorReviewView> allDoctors() {
        return accounts.findByRoleOrderByDisplayNameAsc(Role.DOCTOR).stream().map(this::view).toList();
    }

    @GetMapping("/doctors/pending")
    public List<ApiDtos.DoctorReviewView> pendingDoctors() {
        return accounts.findByRoleAndDoctorApprovedFalseOrderByDisplayNameAsc(Role.DOCTOR)
            .stream()
            .filter(account -> account.enabled)
            .map(this::view)
            .toList();
    }

    @PostMapping("/doctors/{doctorId}/decision")
    public ApiDtos.DoctorReviewView decideDoctor(
        @PathVariable String doctorId,
        @jakarta.validation.Valid @RequestBody ApiDtos.DoctorDecisionRequest decision
    ) {
        Account doctor = accounts.findById(doctorId).orElseThrow(() -> new org.springframework.web.server.ResponseStatusException(org.springframework.http.HttpStatus.NOT_FOUND));
        if (doctor.role != Role.DOCTOR) throw new org.springframework.web.server.ResponseStatusException(org.springframework.http.HttpStatus.NOT_FOUND);
        boolean approved = Boolean.TRUE.equals(decision.approved());
        doctor.doctorApproved = approved;
        doctor.enabled = approved;
        if (!approved) doctor.tokenVersion++;
        accounts.save(doctor);
        if (!approved) {
            refreshTokens.revokeAll(doctor.id);
            shares.closeAllForDoctor(doctor.id);
        }
        var admin = requestUser.current();
        audit.record(admin.id(), doctor.id, approved ? "DOCTOR_APPROVED" : "DOCTOR_REJECTED", approved ? "Admin duyệt tài khoản bác sĩ" : "Admin từ chối tài khoản bác sĩ");
        return view(doctor);
    }

    @GetMapping("/alerts")
    public List<ApiDtos.SecurityAlertView> alerts() {
        var events = audit.securityAlerts().stream().limit(100).toList();
        var ids = new java.util.HashSet<String>();
        events.forEach(event -> { ids.add(event.subjectPatientId); ids.add(event.actorId); });
        var byId = new java.util.HashMap<String, Account>();
        accounts.findAllById(ids).forEach(account -> byId.put(account.id, account));
        return events.stream().map(event -> {
            Account account = byId.get(event.subjectPatientId);
            if (account == null) account = byId.get(event.actorId);
            return new ApiDtos.SecurityAlertView(
                event.action, event.detail, event.occurredAtEpochMs, AuditService.label(event.action),
                account == null ? null : account.email, account == null ? null : account.displayName,
                event.deviceInfo == null || "unknown".equals(event.deviceInfo) ? event.device : event.deviceInfo);
        }).toList();
    }

    /** Every account, so the admin can find a patient who is locked out (AD-05). */
    @GetMapping("/accounts")
    public List<ApiDtos.AccountAdminView> allAccounts() {
        long now = System.currentTimeMillis();
        return accounts.findAll().stream()
            .sorted(java.util.Comparator.comparing((Account a) -> a.role.name()).thenComparing(a -> a.displayName == null ? "" : a.displayName))
            .map(a -> {
                boolean locked = a.lockedUntilEpochMs != null && a.lockedUntilEpochMs > now;
                String status = locked ? "LOCKED" : !a.enabled ? "DISABLED" : a.role == Role.DOCTOR && !a.doctorApproved ? "PENDING" : "ACTIVE";
                return new ApiDtos.AccountAdminView(a.id, a.email, a.displayName, a.role.name(), status, locked ? a.lockedUntilEpochMs : null);
            })
            .toList();
    }

    /** Lifts the 15-minute lock after too many wrong passwords, e.g. when the owner called the clinic (AD-05). */
    @PostMapping("/accounts/{accountId}/unlock")
    public ApiDtos.AccountAdminView unlock(@PathVariable String accountId) {
        Account account = accounts.findById(accountId).orElseThrow(() -> new org.springframework.web.server.ResponseStatusException(org.springframework.http.HttpStatus.NOT_FOUND, "Không tìm thấy tài khoản"));
        account.lockedUntilEpochMs = null;
        account.failedLoginAttempts = 0;
        accounts.save(account);
        var admin = requestUser.current();
        audit.record(admin.id(), account.id, "ACCOUNT_UNLOCKED", "Admin mở khóa tài khoản");
        return allAccounts().stream().filter(a -> a.id().equals(account.id)).findFirst().orElseThrow();
    }

    @PostMapping("/audit/verify")
    public ApiDtos.IntegrityResponse verifyAudit() {
        requestUser.current();
        return audit.verify();
    }

    private ApiDtos.DoctorReviewView view(Account doctor) {
        String status = doctor.doctorApproved && doctor.enabled ? "APPROVED" : doctor.enabled ? "PENDING" : "DISABLED";
        return new ApiDtos.DoctorReviewView(doctor.id, doctor.email, doctor.displayName, doctor.organization, doctor.doctorApproved, status);
    }
}
