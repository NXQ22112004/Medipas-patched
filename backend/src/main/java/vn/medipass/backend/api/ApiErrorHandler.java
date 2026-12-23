package vn.medipass.backend.api;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.validation.ConstraintViolation;
import java.time.Instant;
import java.util.LinkedHashMap;
import java.util.Map;
import org.springframework.http.HttpStatus;
import org.springframework.http.HttpStatusCode;
import org.springframework.http.ResponseEntity;
import org.springframework.http.converter.HttpMessageNotReadableException;
import org.springframework.validation.FieldError;
import org.springframework.web.HttpRequestMethodNotSupportedException;
import org.springframework.web.bind.MethodArgumentNotValidException;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;
import org.springframework.web.server.ResponseStatusException;
import org.springframework.web.servlet.resource.NoResourceFoundException;

/**
 * Turns every API error into the same JSON shape with a Vietnamese, human-readable "message"
 * (BS-08). The app shows "message" as-is, so it must never be a framework text such as
 * "Validation failed for object=..." or "404 NOT_FOUND".
 */
@RestControllerAdvice
public class ApiErrorHandler {
    private static final org.slf4j.Logger log = org.slf4j.LoggerFactory.getLogger(ApiErrorHandler.class);
    private static final Map<String, String> FIELD_LABELS = Map.ofEntries(
        Map.entry("email", "Email"),
        Map.entry("password", "Mật khẩu"),
        Map.entry("code", "Mã OTP"),
        Map.entry("displayName", "Họ và tên"),
        Map.entry("role", "Vai trò"),
        Map.entry("organization", "Cơ sở công tác"),
        Map.entry("refreshToken", "Phiên đăng nhập"),
        Map.entry("scopes", "Mục chia sẻ"),
        Map.entry("durationMinutes", "Thời hạn chia sẻ"),
        Map.entry("token", "Mã chia sẻ"),
        Map.entry("approved", "Quyết định"),
        Map.entry("scope", "Loại hồ sơ"),
        Map.entry("title", "Tên hồ sơ"),
        Map.entry("content", "Nội dung"),
        Map.entry("facility", "Cơ sở y tế"),
        Map.entry("clinician", "Bác sĩ"),
        Map.entry("diagnosis", "Chẩn đoán")
    );

    @ExceptionHandler(MethodArgumentNotValidException.class)
    public ResponseEntity<Map<String, Object>> invalid(MethodArgumentNotValidException exception, HttpServletRequest request) {
        FieldError error = exception.getBindingResult().getFieldError();
        return body(HttpStatus.BAD_REQUEST, error == null ? "Dữ liệu gửi lên không hợp lệ" : describe(error), request);
    }

    @ExceptionHandler(HttpMessageNotReadableException.class)
    public ResponseEntity<Map<String, Object>> unreadable(HttpServletRequest request) {
        return body(HttpStatus.BAD_REQUEST, "Dữ liệu gửi lên không đúng định dạng", request);
    }

    @ExceptionHandler(NoResourceFoundException.class)
    public ResponseEntity<Map<String, Object>> notFound(HttpServletRequest request) {
        return body(HttpStatus.NOT_FOUND, "Không tìm thấy chức năng hoặc dữ liệu yêu cầu", request);
    }

    @ExceptionHandler(HttpRequestMethodNotSupportedException.class)
    public ResponseEntity<Map<String, Object>> methodNotAllowed(HttpServletRequest request) {
        return body(HttpStatus.METHOD_NOT_ALLOWED, "Thao tác này không được hỗ trợ", request);
    }

    @ExceptionHandler(ResponseStatusException.class)
    public ResponseEntity<Map<String, Object>> status(ResponseStatusException exception, HttpServletRequest request) {
        String reason = exception.getReason();
        return body(exception.getStatusCode(), reason == null || reason.isBlank() ? defaultMessage(exception.getStatusCode()) : reason, request);
    }

    @ExceptionHandler(org.springframework.dao.DataIntegrityViolationException.class)
    public ResponseEntity<Map<String, Object>> conflict(org.springframework.dao.DataIntegrityViolationException exception, HttpServletRequest request) {
        log.warn("Conflicting write on {}: {}", request.getRequestURI(), exception.getClass().getSimpleName());
        return body(HttpStatus.CONFLICT, defaultMessage(HttpStatus.CONFLICT), request);
    }

    /** Anything unexpected: details go to the log only. The text used to reach the phone, SQL included (MC2-01). */
    @ExceptionHandler(RuntimeException.class)
    public ResponseEntity<Map<String, Object>> unexpected(RuntimeException exception, HttpServletRequest request) {
        if (exception instanceof org.springframework.security.access.AccessDeniedException
            || exception instanceof org.springframework.security.core.AuthenticationException) {
            throw exception; // Spring Security turns these into 403 / 401.
        }
        if (exception instanceof org.springframework.web.ErrorResponse known) {
            return body(known.getStatusCode(), defaultMessage(known.getStatusCode()), request);
        }
        if (exception instanceof org.springframework.beans.TypeMismatchException) {
            return body(HttpStatus.BAD_REQUEST, defaultMessage(HttpStatus.BAD_REQUEST), request);
        }
        log.error("Unexpected error on {} {}", request.getMethod(), request.getRequestURI(), exception);
        return body(HttpStatus.INTERNAL_SERVER_ERROR, defaultMessage(HttpStatus.INTERNAL_SERVER_ERROR), request);
    }

    static String describe(FieldError error) {
        String field = error.getField().replaceAll("\\[\\d+]", "");
        String label = FIELD_LABELS.getOrDefault(field, "Dữ liệu");
        String code = error.getCode() == null ? "" : error.getCode();
        return switch (code) {
            case "NotBlank", "NotEmpty", "NotNull" -> label + " không được để trống";
            case "Email" -> "Email không hợp lệ";
            case "Size" -> label + sizeHint(error);
            case "Min", "Max" -> label + " không hợp lệ";
            default -> label + " không hợp lệ";
        };
    }

    private static String sizeHint(FieldError error) {
        try {
            Map<String, Object> attributes = error.unwrap(ConstraintViolation.class).getConstraintDescriptor().getAttributes();
            int min = ((Number) attributes.getOrDefault("min", 0)).intValue();
            int max = ((Number) attributes.getOrDefault("max", Integer.MAX_VALUE)).intValue();
            if (min > 0 && min == max) return " phải gồm đúng " + max + " ký tự";
            if (min > 0 && max == Integer.MAX_VALUE) return " phải có ít nhất " + min + " ký tự";
            if (min > 0) return " phải dài từ " + min + " đến " + max + " ký tự";
            return " tối đa " + max + " ký tự";
        } catch (RuntimeException ignored) {
            return " có độ dài không hợp lệ";
        }
    }

    private static String defaultMessage(HttpStatusCode status) {
        return switch (status.value()) {
            case 400 -> "Dữ liệu gửi lên không hợp lệ";
            case 401 -> "Phiên đăng nhập hết hạn, hãy đăng nhập lại";
            case 403 -> "Bạn không có quyền thực hiện thao tác này";
            case 404 -> "Không tìm thấy dữ liệu yêu cầu";
            case 409 -> "Dữ liệu đã thay đổi hoặc đã được xử lý";
            case 410 -> "Mã đã hết hạn hoặc đã được dùng";
            case 429 -> "Thao tác quá nhanh, vui lòng thử lại sau";
            default -> "Máy chủ gặp lỗi, vui lòng thử lại";
        };
    }

    private static ResponseEntity<Map<String, Object>> body(HttpStatusCode status, String message, HttpServletRequest request) {
        Map<String, Object> body = new LinkedHashMap<>();
        body.put("timestamp", Instant.now().toString());
        body.put("status", status.value());
        HttpStatus known = HttpStatus.resolve(status.value());
        body.put("error", known == null ? "" : known.getReasonPhrase());
        body.put("message", message);
        body.put("path", request.getRequestURI());
        return ResponseEntity.status(status).body(body);
    }
}
