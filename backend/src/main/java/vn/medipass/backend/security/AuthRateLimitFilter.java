package vn.medipass.backend.security;

import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.io.IOException;
import java.util.ArrayDeque;
import java.util.Deque;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;
import org.springframework.web.filter.OncePerRequestFilter;

/**
 * Limits unauthenticated auth requests (login, refresh, OTP, register) per client IP.
 * Slows down password spraying and stops one attacker from locking many accounts quickly.
 * In-memory: for several server instances use a shared store (e.g. Redis) instead.
 */
@Component
public class AuthRateLimitFilter extends OncePerRequestFilter {
    private static final long WINDOW_MS = 60_000L;
    private final int limitPerMinute;
    private final Map<String, Deque<Long>> hits = new ConcurrentHashMap<>();

    public AuthRateLimitFilter(@Value("${app.security.auth-rate-limit-per-minute:30}") int limitPerMinute) {
        this.limitPerMinute = limitPerMinute;
    }

    @Override
    protected boolean shouldNotFilter(HttpServletRequest request) {
        String uri = request.getRequestURI();
        // Refreshing a session needs a valid 256-bit refresh token, so it cannot be used to guess passwords. Counting it
        // made a whole clinic behind one wifi address hit the limit just by keeping its apps signed in (CH-03).
        return !("POST".equals(request.getMethod()) && uri.startsWith("/api/auth/")
            && !uri.equals("/api/auth/logout") && !uri.equals("/api/auth/logout-all") && !uri.equals("/api/auth/refresh"));
    }

    @Override
    protected void doFilterInternal(HttpServletRequest request, HttpServletResponse response, FilterChain chain)
        throws ServletException, IOException {
        long now = System.currentTimeMillis();
        Deque<Long> window = hits.computeIfAbsent(request.getRemoteAddr(), key -> new ArrayDeque<>());
        boolean allowed;
        synchronized (window) {
            while (!window.isEmpty() && window.peekFirst() <= now - WINDOW_MS) window.pollFirst();
            allowed = window.size() < limitPerMinute;
            if (allowed) window.addLast(now);
        }
        if (hits.size() > 10_000) hits.entrySet().removeIf(entry -> entry.getValue().isEmpty());
        if (!allowed) {
            response.setStatus(429);
            response.setHeader("Retry-After", "60");
            response.setContentType("application/json;charset=UTF-8");
            response.getWriter().write("{\"status\":429,\"message\":\"Quá nhiều yêu cầu, vui lòng thử lại sau 1 phút\"}");
            return;
        }
        chain.doFilter(request, response);
    }
}
