package vn.medipass.backend.controller;

import java.util.List;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.server.ResponseStatusException;
import vn.medipass.backend.api.ApiDtos;
import vn.medipass.backend.domain.AuditEvent;
import vn.medipass.backend.domain.Role;
import vn.medipass.backend.repo.AccountRepository;
import vn.medipass.backend.security.RequestUser;
import vn.medipass.backend.security.SessionUser;
import vn.medipass.backend.service.AuditService;

@RestController
@RequestMapping("/api/audit")
public class AuditController {
    private final AuditService audit;
    private final AccountRepository accounts;
    private final RequestUser requestUser;

    public AuditController(AuditService audit, AccountRepository accounts, RequestUser requestUser) {
        this.audit = audit;
        this.accounts = accounts;
        this.requestUser = requestUser;
    }

    @GetMapping
    public List<ApiDtos.AuditView> mine() {
        SessionUser user = requestUser.current();
        List<AuditEvent> events = switch (user.role()) {
            case PATIENT -> audit.patientEvents(user.id());
            case DOCTOR -> audit.actorEvents(user.id());
            case ADMIN -> throw new ResponseStatusException(HttpStatus.FORBIDDEN, "Admin không truy cập nhật ký hồ sơ cá nhân");
        };
        return events.stream().limit(100).map(this::view).toList();
    }

    private ApiDtos.AuditView view(AuditEvent event) {
        String actor = accounts.findById(event.actorId).map(account -> account.displayName).orElse("system".equals(event.actorId) ? "Hệ thống" : event.actorId);
        return new ApiDtos.AuditView(
            event.id, actor, event.action, event.detail, event.device, event.deviceInfo, event.resourceId,
            event.occurredAtEpochMs, event.previousHash, event.hash
        );
    }
}
