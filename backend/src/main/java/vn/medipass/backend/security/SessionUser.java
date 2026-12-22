package vn.medipass.backend.security;

import vn.medipass.backend.domain.Role;

/** [deviceId] is the app install the access token was issued to, or null for older tokens. */
public record SessionUser(String id, String email, String displayName, Role role, String deviceId) {
    public SessionUser(String id, String email, String displayName, Role role) {
        this(id, email, displayName, role, null);
    }
}
