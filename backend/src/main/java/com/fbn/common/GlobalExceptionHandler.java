package com.fbn.common;

import jakarta.persistence.OptimisticLockException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.validation.ConstraintViolationException;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.dao.PessimisticLockingFailureException;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.http.converter.HttpMessageNotReadableException;
import org.springframework.orm.ObjectOptimisticLockingFailureException;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.security.authorization.AuthorizationDeniedException;
import org.springframework.web.bind.MethodArgumentNotValidException;
import org.springframework.web.bind.MissingServletRequestParameterException;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;
import org.springframework.web.method.annotation.MethodArgumentTypeMismatchException;
import org.springframework.web.multipart.MaxUploadSizeExceededException;
import org.springframework.web.servlet.resource.NoResourceFoundException;

import java.time.Instant;
import java.util.LinkedHashMap;
import java.util.Map;

@RestControllerAdvice
public class GlobalExceptionHandler {
    private static final Logger log = LoggerFactory.getLogger(GlobalExceptionHandler.class);

    @ExceptionHandler(ApiException.class)
    public ResponseEntity<ApiError> api(ApiException ex, HttpServletRequest req) {
        return build(ex.getStatus(), ex.getCode(), ex.getMessage(), req, null);
    }

    @ExceptionHandler(MethodArgumentNotValidException.class)
    public ResponseEntity<ApiError> validation(MethodArgumentNotValidException ex, HttpServletRequest req) {
        Map<String, String> fields = new LinkedHashMap<>();
        ex.getBindingResult().getFieldErrors().forEach(f -> fields.putIfAbsent(f.getField(), f.getDefaultMessage()));
        ex.getBindingResult().getGlobalErrors().forEach(g -> fields.putIfAbsent(g.getObjectName(), g.getDefaultMessage()));
        return build(HttpStatus.BAD_REQUEST, "VALIDATION_FAILED", "Please correct the highlighted fields", req, fields);
    }

    @ExceptionHandler(ConstraintViolationException.class)
    public ResponseEntity<ApiError> constraint(ConstraintViolationException ex, HttpServletRequest req) {
        Map<String, String> fields = new LinkedHashMap<>();
        ex.getConstraintViolations().forEach(v -> fields.put(v.getPropertyPath().toString(), v.getMessage()));
        return build(HttpStatus.BAD_REQUEST, "VALIDATION_FAILED", "Invalid request", req, fields);
    }

    @ExceptionHandler({HttpMessageNotReadableException.class, MethodArgumentTypeMismatchException.class,
            MissingServletRequestParameterException.class, IllegalArgumentException.class})
    public ResponseEntity<ApiError> badRequest(Exception ex, HttpServletRequest req) {
        return build(HttpStatus.BAD_REQUEST, "BAD_REQUEST", "Malformed or invalid request", req, null);
    }

    @ExceptionHandler({AccessDeniedException.class, AuthorizationDeniedException.class})
    public ResponseEntity<ApiError> denied(Exception ex, HttpServletRequest req) {
        return build(HttpStatus.FORBIDDEN, "FORBIDDEN", "You do not have permission to perform this action", req, null);
    }

    @ExceptionHandler({ObjectOptimisticLockingFailureException.class, OptimisticLockException.class,
            PessimisticLockingFailureException.class})
    public ResponseEntity<ApiError> concurrency(Exception ex, HttpServletRequest req) {
        return build(HttpStatus.CONFLICT, "CONCURRENT_MODIFICATION",
                "This record was changed by someone else. Please reload and try again.", req, null);
    }

    @ExceptionHandler(DataIntegrityViolationException.class)
    public ResponseEntity<ApiError> integrity(DataIntegrityViolationException ex, HttpServletRequest req) {
        String msg = String.valueOf(ex.getMostSpecificCause().getMessage());
        String friendly = friendlyDbMessage(msg);
        log.warn("Data integrity violation on {}: {}", req.getRequestURI(), msg);
        return build(HttpStatus.CONFLICT, "DATA_CONFLICT", friendly, req, null);
    }

    @ExceptionHandler(MaxUploadSizeExceededException.class)
    public ResponseEntity<ApiError> tooLarge(Exception ex, HttpServletRequest req) {
        return build(HttpStatus.PAYLOAD_TOO_LARGE, "FILE_TOO_LARGE", "File exceeds the maximum allowed size (20 MB)", req, null);
    }

    @ExceptionHandler(NoResourceFoundException.class)
    public ResponseEntity<ApiError> noResource(Exception ex, HttpServletRequest req) {
        return build(HttpStatus.NOT_FOUND, "NOT_FOUND", "Resource not found", req, null);
    }

    @ExceptionHandler(Exception.class)
    public ResponseEntity<ApiError> unexpected(Exception ex, HttpServletRequest req) {
        String msg = String.valueOf(ex.getMessage());
        Throwable root = ex;
        while (root.getCause() != null) root = root.getCause();
        String rootMsg = String.valueOf(root.getMessage());
        if (rootMsg.contains("FBN_")) {
            return build(HttpStatus.CONFLICT, "DATA_CONFLICT", friendlyDbMessage(rootMsg), req, null);
        }
        log.error("Unhandled error on {} {}: {}", req.getMethod(), req.getRequestURI(), msg, ex);
        return build(HttpStatus.INTERNAL_SERVER_ERROR, "INTERNAL_ERROR", "An unexpected error occurred", req, null);
    }

    static String friendlyDbMessage(String msg) {
        if (msg == null) return "The request conflicts with existing data";
        if (msg.contains("FBN_OVERBOOKED")) return "Not enough availability for the selected time. Please choose another slot or quantity.";
        if (msg.contains("FBN_UNBALANCED")) return "Journal entry is not balanced (total debit must equal total credit)";
        if (msg.contains("FBN_IMMUTABLE")) return "This record is final and cannot be modified. Use the correction/reversal workflow.";
        if (msg.contains("uq_vote_once")) return "You have already voted on this proposal";
        if (msg.contains("uq_attendance_day")) return "Attendance for this worker and date already exists";
        if (msg.contains("ux_salary_period")) return "A salary record already exists for this worker and period";
        if (msg.contains("ux_users_email_lower")) return "An account with this email already exists";
        if (msg.contains("ux_users_phone")) return "An account with this phone number already exists";
        if (msg.contains("idempotency_key")) return "This payment has already been processed";
        if (msg.contains("run_key") || msg.contains("financial_period_id")) return "Monthly closing for this period has already run";
        if (msg.contains("ux_distribution_active")) return "An active distribution proposal already exists for this period";
        if (msg.contains("ux_approvals_pending_reference")) return "An approval is already pending for this item";
        if (msg.contains("ux_refund_open_per_payment")) return "A refund request is already open for this payment";
        if (msg.contains("unique") || msg.contains("duplicate")) return "A record with these details already exists";
        if (msg.contains("foreign key")) return "Referenced record does not exist or is still in use";
        if (msg.contains("check constraint")) return "The values provided violate a data rule";
        return "The request conflicts with existing data";
    }

    private ResponseEntity<ApiError> build(HttpStatus status, String code, String message, HttpServletRequest req,
                                           Map<String, String> fields) {
        return ResponseEntity.status(status)
                .body(new ApiError(Instant.now(), status.value(), code, message, req.getRequestURI(), fields));
    }
}
