package com.influencer.notification.api.web.error;

import com.influencer.notification.core.domain.exception.DuplicateDeviceTokenException;
import com.influencer.notification.core.domain.exception.NotificationNotFoundException;
import com.influencer.notification.core.domain.exception.OperationNotPermittedException;
import com.influencer.notification.core.domain.exception.PushFailedException;
import jakarta.servlet.http.HttpServletRequest;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.HttpStatus;
import org.springframework.http.HttpStatusCode;
import org.springframework.http.ResponseEntity;
import org.springframework.http.converter.HttpMessageNotReadableException;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.security.authorization.AuthorizationDeniedException;
import org.springframework.web.HttpMediaTypeNotSupportedException;
import org.springframework.web.HttpRequestMethodNotSupportedException;
import org.springframework.web.bind.MissingRequestHeaderException;
import org.springframework.validation.FieldError;
import org.springframework.web.bind.MethodArgumentNotValidException;
import org.springframework.web.bind.MissingServletRequestParameterException;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;
import org.springframework.web.method.annotation.MethodArgumentTypeMismatchException;
import org.springframework.web.multipart.MultipartException;
import org.springframework.web.multipart.support.MissingServletRequestPartException;
import org.springframework.web.server.ResponseStatusException;
import org.springframework.web.servlet.NoHandlerFoundException;
import org.springframework.web.servlet.resource.NoResourceFoundException;

import java.time.LocalDateTime;
import java.util.LinkedHashMap;
import java.util.Map;

/** Anh xa exception -> body loi thong nhat: {timestamp, code, status, error, message}. */
@RestControllerAdvice
public class GlobalExceptionHandler {

    private static final Logger log = LoggerFactory.getLogger(GlobalExceptionHandler.class);

    private static final Map<Class<?>, ErrorCode> STATUS_BY_EXCEPTION = new LinkedHashMap<>();

    static {
        STATUS_BY_EXCEPTION.put(NotificationNotFoundException.class, ErrorCode.NOTI_001);
        STATUS_BY_EXCEPTION.put(DuplicateDeviceTokenException.class, ErrorCode.NOTI_002);
        STATUS_BY_EXCEPTION.put(PushFailedException.class, ErrorCode.NOTI_003);
        STATUS_BY_EXCEPTION.put(OperationNotPermittedException.class, ErrorCode.NOTI_004);
        STATUS_BY_EXCEPTION.put(IllegalArgumentException.class, ErrorCode.REQ_001);
    }

    @ExceptionHandler(MethodArgumentNotValidException.class)
    public ResponseEntity<ErrorResponse> handleValidation(MethodArgumentNotValidException ex) {
        Map<String, String> errors = new LinkedHashMap<>();
        for (FieldError fieldError : ex.getBindingResult().getFieldErrors()) {
            errors.putIfAbsent(fieldError.getField(), fieldError.getDefaultMessage());
        }
        return build(ErrorCode.REQ_001, "Validation failed", errors);
    }

    @ExceptionHandler({HttpMessageNotReadableException.class,
            MissingServletRequestParameterException.class,
            MissingServletRequestPartException.class,
            MissingRequestHeaderException.class,
            MethodArgumentTypeMismatchException.class,
            MultipartException.class})
    public ResponseEntity<ErrorResponse> handleMalformed(Exception ex, HttpServletRequest request) {
        return build(ErrorCode.REQ_002, "Malformed request: " + request.getRequestURI(), null);
    }

    /** AuthorizationDeniedException (Spring Security 6.3+) la con cua AccessDeniedException. */
    @ExceptionHandler({AccessDeniedException.class, AuthorizationDeniedException.class})
    public ResponseEntity<ErrorResponse> handleAccessDenied(AccessDeniedException ex) {
        return build(ErrorCode.NOTI_004, "Access Denied", null);
    }

    /** 405 + header Allow (truoc day roi vao handler Throwable -> 500). */
    @ExceptionHandler(HttpRequestMethodNotSupportedException.class)
    public ResponseEntity<ErrorResponse> handleMethodNotAllowed(HttpRequestMethodNotSupportedException ex) {
        return ResponseEntity.status(HttpStatus.METHOD_NOT_ALLOWED).headers(ex.getHeaders())
                .body(ErrorResponse.of(LocalDateTime.now(), ErrorCode.REQ_004,
                        "Method " + ex.getMethod() + " not supported"));
    }

    /** 415 + header Accept. */
    @ExceptionHandler(HttpMediaTypeNotSupportedException.class)
    public ResponseEntity<ErrorResponse> handleMediaType(HttpMediaTypeNotSupportedException ex) {
        return ResponseEntity.status(HttpStatus.UNSUPPORTED_MEDIA_TYPE).headers(ex.getHeaders())
                .body(ErrorResponse.of(LocalDateTime.now(), ErrorCode.REQ_005,
                        "Content-Type " + ex.getContentType() + " not supported"));
    }

    @ExceptionHandler(NoResourceFoundException.class)
    public ResponseEntity<ErrorResponse> handleNoResource(NoResourceFoundException ex) {
        return build(ErrorCode.NOTI_001, "Not Found: /" + ex.getResourcePath(), null);
    }

    @ExceptionHandler(NoHandlerFoundException.class)
    public ResponseEntity<ErrorResponse> handleNoHandler(NoHandlerFoundException ex) {
        return build(ErrorCode.NOTI_001, "Not Found: " + ex.getRequestURL(), null);
    }

    /** Giu status + reason + header cua ResponseStatusException thay vi doi thanh 500. */
    @ExceptionHandler(ResponseStatusException.class)
    public ResponseEntity<ErrorResponse> handleResponseStatus(ResponseStatusException ex) {
        HttpStatusCode statusCode = ex.getStatusCode();
        HttpStatus resolved = HttpStatus.resolve(statusCode.value());
        String error = resolved != null ? resolved.getReasonPhrase() : String.valueOf(statusCode.value());
        String message = ex.getReason() != null ? ex.getReason() : error;
        if (statusCode.is5xxServerError()) {
            log.warn("ResponseStatusException {}: {}", statusCode.value(), message);
        }
        ErrorResponse body = new ErrorResponse(LocalDateTime.now(), codeForStatus(statusCode),
                statusCode.value(), error, message, null);
        return ResponseEntity.status(statusCode).headers(ex.getHeaders()).body(body);
    }

    private static String codeForStatus(HttpStatusCode status) {
        for (ErrorCode code : ErrorCode.values()) {
            if (code.getStatus().value() == status.value() && code != ErrorCode.REQ_001
                    && code != ErrorCode.NOTI_002 && code != ErrorCode.NOTI_003) {
                return code.getCode();
            }
        }
        return status.is4xxClientError() ? ErrorCode.REQ_002.getCode() : ErrorCode.SYS_001.getCode();
    }

    @ExceptionHandler(ApiException.class)
    public ResponseEntity<ErrorResponse> handleApi(ApiException ex) {
        return build(ex.getErrorCode(), ex.getMessage(), null);
    }

    @ExceptionHandler(Throwable.class)
    public ResponseEntity<ErrorResponse> handleAny(Throwable ex, HttpServletRequest request) {
        ErrorCode errorCode = STATUS_BY_EXCEPTION.entrySet().stream()
                .filter(entry -> entry.getKey().isAssignableFrom(ex.getClass()))
                .map(Map.Entry::getValue)
                .findFirst()
                .orElse(null);

        if (errorCode != null) {
            return build(errorCode, ex.getMessage(), null);
        }

        log.error("Unhandled exception on {} {}", request.getMethod(), request.getRequestURI(), ex);
        return build(ErrorCode.SYS_001, "Internal server error", null);
    }

    private ResponseEntity<ErrorResponse> build(ErrorCode errorCode, String message,
                                                Map<String, String> errors) {
        ErrorResponse body = errors == null
                ? ErrorResponse.of(LocalDateTime.now(), errorCode, message)
                : ErrorResponse.of(LocalDateTime.now(), errorCode, message, errors);
        return ResponseEntity.status(HttpStatus.valueOf(errorCode.getStatus().value())).body(body);
    }
}
