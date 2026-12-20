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

    public AdminController(AccountRepository accounts, RequestUser requestUser, AuditService audit,
                           vn.medipass.backend.service.RefreshTokenService refreshTokens) {
        this.accounts = accounts;
        this.requestUser = requestUser;
        this.audit = audit;
        this.refreshTokens = refreshTokens;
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
        @RequestBody ApiDtos.DoctorDecisionRequest decision
    ) {
        Account doctor = accounts.findById(doctorId).orElseThrow(() -> new org.springframework.web.server.ResponseStatusException(org.springframework.http.HttpStatus.NOT_FOUND));
        if (doctor.role != Role.DOCTOR) throw new org.springframework.web.server.ResponseStatusException(org.springframework.http.HttpStatus.NOT_FOUND);
        boolean approved = Boolean.TRUE.equals(decision.approved());
        doctor.doctorApproved = approved;
        doctor.enabled = approved;
        if (!approved) doctor.tokenVersion++;
        accounts.save(doctor);
        if (!approved) refreshTokens.revokeAll(doctor.id);
        var admin = requestUser.current();
        audit.record(admin.id(), doctor.id, approved ? "DOCTOR_APPROVED" : "DOCTOR_REJECTED", approved ? "Admin duyệt tài khoản bác sĩ" : "Admin từ chối tài khoản bác sĩ");
        return view(doctor);
    }

    @GetMapping("/alerts")
    public List<ApiDtos.SecurityAlertView> alerts() {
        return audit.securityAlerts().stream()
            .limit(100)
            .map(event -> new ApiDtos.SecurityAlertView(event.action, event.detail, event.occurredAtEpochMs))
            .toList();
    }

    @PostMapping("/audit/verify")
    public ApiDtos.IntegrityResponse verifyAudit() {
        requestUser.current();
        return audit.verify();
    }

    private ApiDtos.DoctorReviewView view(Account doctor) {
        return new ApiDtos.DoctorReviewView(doctor.id, doctor.email, doctor.displayName, doctor.organization, doctor.doctorApproved);
    }
}
