package vn.medipass.backend.security;

import vn.medipass.backend.domain.Role;

public record SessionUser(String id, String email, String displayName, Role role) {}
