package vn.medipass.backend.security;

import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.stereotype.Component;
import vn.medipass.backend.domain.Role;

@Component
public class RequestUser {
    public SessionUser require(Role role) {
        Authentication authentication = SecurityContextHolder.getContext().getAuthentication();
        if (authentication == null || !(authentication.getPrincipal() instanceof SessionUser user)) {
            throw new org.springframework.security.access.AccessDeniedException("Authentication required");
        }
        if (user.role() != role) {
            throw new org.springframework.security.access.AccessDeniedException("Required role: " + role);
        }
        return user;
    }

    public SessionUser current() {
        Authentication authentication = SecurityContextHolder.getContext().getAuthentication();
        if (authentication == null || !(authentication.getPrincipal() instanceof SessionUser user)) {
            throw new org.springframework.security.access.AccessDeniedException("Authentication required");
        }
        return user;
    }
}
