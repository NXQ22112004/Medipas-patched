package vn.medipass.backend.controller;

import jakarta.validation.Valid;
import java.util.List;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;
import vn.medipass.backend.api.ApiDtos;
import vn.medipass.backend.security.RequestUser;
import vn.medipass.backend.security.SessionUser;
import vn.medipass.backend.service.ShareService;

@RestController
@RequestMapping("/api/shares")
public class ShareController {
    private final ShareService shares;
    private final RequestUser requestUser;

    public ShareController(ShareService shares, RequestUser requestUser) {
        this.shares = shares;
        this.requestUser = requestUser;
    }

    @PostMapping
    public ApiDtos.ShareCreated create(@Valid @RequestBody ApiDtos.CreateShareRequest request) {
        return shares.create(requestUser.current(), request);
    }

    @PostMapping("/claim")
    public ApiDtos.ClaimResponse claim(@Valid @RequestBody ApiDtos.ClaimRequest request) {
        return shares.claim(requestUser.current(), request);
    }

    @GetMapping("/{shareId}")
    public ApiDtos.ShareView one(@PathVariable String shareId) {
        return shares.findView(shareId, requestUser.current());
    }

    @GetMapping("/pending")
    public ResponseEntity<ApiDtos.ShareView> pending() {
        ApiDtos.ShareView pending = shares.pendingForPatient(requestUser.current());
        return pending == null ? ResponseEntity.noContent().build() : ResponseEntity.ok(pending);
    }

    @GetMapping("/mine")
    public List<ApiDtos.ShareView> mine() {
        return shares.mine(requestUser.current());
    }

    @GetMapping("/active")
    public List<ApiDtos.ShareView> activeForDoctor() {
        return shares.activeForDoctor(requestUser.current());
    }

    /** Doctor: waiting, active and recently closed sessions (last 24 h). */
    @GetMapping("/doctor")
    public List<ApiDtos.ShareView> doctorSessions() {
        return shares.doctorSessions(requestUser.current());
    }

    /** Doctor: own notes and whether the patient approved them. */
    @GetMapping("/notes/mine")
    public List<ApiDtos.NoteView> myNotes() {
        return shares.doctorNotes(requestUser.current());
    }

    @PostMapping("/{shareId}/decision")
    public ApiDtos.DecisionResponse decide(
        @PathVariable String shareId,
        @Valid @RequestBody ApiDtos.DecisionRequest request
    ) {
        return shares.decide(requestUser.current(), shareId, request);
    }

    @PostMapping("/{shareId}/revoke")
    public ApiDtos.ShareView revoke(@PathVariable String shareId) {
        return shares.revoke(requestUser.current(), shareId);
    }

    @GetMapping("/{shareId}/records")
    public List<ApiDtos.HealthRecordView> records(@PathVariable String shareId) {
        return shares.sharedRecords(requestUser.current(), shareId);
    }

    @PostMapping("/{shareId}/notes")
    public ApiDtos.NoteView addNote(
        @PathVariable String shareId,
        @Valid @RequestBody ApiDtos.CreateNoteRequest request
    ) {
        return shares.createNote(requestUser.current(), shareId, request);
    }

    @GetMapping("/notes/pending")
    public List<ApiDtos.NoteView> pendingNotes() {
        return shares.pendingNotes(requestUser.current());
    }

    @PatchMapping("/notes/{noteId}")
    public ApiDtos.NoteView reviewNote(
        @PathVariable String noteId,
        @Valid @RequestBody ApiDtos.NoteReviewRequest request
    ) {
        return shares.reviewNote(requestUser.current(), noteId, request);
    }
}
