package vn.medipass.backend.controller;

import jakarta.validation.Valid;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RestController;
import vn.medipass.backend.api.ApiDtos;
import vn.medipass.backend.security.RequestUser;
import vn.medipass.backend.security.SessionUser;
import vn.medipass.backend.service.AuthService;

@RestController
@RequestMapping("/api/auth")
public class AuthController {
    private final AuthService auth;
    private final RequestUser requestUser;

    public AuthController(AuthService auth, RequestUser requestUser) {
        this.auth = auth;
        this.requestUser = requestUser;
    }

    @PostMapping("/login")
    public ApiDtos.LoginResponse login(
        @Valid @RequestBody ApiDtos.LoginRequest request,
        @RequestHeader(value = "X-MediPass-Device-Id", required = false) String deviceId
    ) {
        return auth.login(request, deviceId);
    }

    @PostMapping("/refresh")
    public ApiDtos.RefreshResponse refresh(
        @Valid @RequestBody ApiDtos.RefreshRequest request,
        @RequestHeader(value = "X-MediPass-Device-Id", required = false) String deviceId
    ) {
        return auth.refresh(request, deviceId);
    }

    @GetMapping("/me")
    public ApiDtos.UserView me() {
        return auth.current(requestUser.current());
    }

    @PostMapping("/logout")
    public ResponseEntity<Void> logout() {
        auth.logout(requestUser.current());
        return ResponseEntity.noContent().build();
    }

    @PostMapping("/logout-all")
    public ResponseEntity<Void> logoutAll() {
        auth.logoutEverywhere(requestUser.current());
        return ResponseEntity.noContent().build();
    }
}
