package com.youpass.backend.exception;

import com.youpass.backend.exception.business.ResourceNotFoundException;
import com.youpass.backend.exception.system.EmailAlreadyExistException;
import com.youpass.backend.exception.system.InvalidCredentialException;
import com.youpass.backend.exception.system.TaskRejectException;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.web.HttpMediaTypeNotSupportedException;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;
import java.time.LocalDateTime;
import java.util.LinkedHashMap;
import java.util.Map;

@RestControllerAdvice
public class GlobalExceptionHandler {
    @ExceptionHandler(com.youpass.backend.service.vocabulary.VocabularyTutor.Unavailable.class)
    public ResponseEntity<Map<String,Object>> tutorUnavailable(RuntimeException ex) {
        return ResponseEntity.status(503).body(Map.of("code","VOCABULARY_UNAVAILABLE","message",ex.getMessage()));
    }

    @ExceptionHandler(com.youpass.backend.service.exam.ExamAttemptException.class)
    public ResponseEntity<Map<String,Object>> handleAttemptConflict(com.youpass.backend.service.exam.ExamAttemptException ex) {
        return ResponseEntity.status(409).body(Map.of("status",409,"code",ex.getCode(),"message",ex.getMessage()));
    }

    @ExceptionHandler(com.youpass.backend.service.exam.ExamEditValidationException.class)
    public ResponseEntity<Map<String,Object>> handleExamValidation(com.youpass.backend.service.exam.ExamEditValidationException ex) {
        var issues = ex.getIssues().stream().map(i -> Map.of(
                "code", i.getCode(), "path", i.getFieldPath(), "message", i.getMessage())).toList();
        return ResponseEntity.badRequest().body(Map.of("code", "EXAM_VALIDATION_FAILED", "issues", issues));
    }

    @ExceptionHandler(com.youpass.backend.service.exam.ExamEditConflict.class)
    public ResponseEntity<Map<String, Object>> handleExamConflict(com.youpass.backend.service.exam.ExamEditConflict ex) {
        return ResponseEntity.status(409).body(Map.of("status", 409, "code", "EXAM_EDIT_CONFLICT", "message", ex.getMessage()));
    }

    @ExceptionHandler({org.springframework.http.converter.HttpMessageNotReadableException.class,
            org.springframework.web.bind.MethodArgumentNotValidException.class,
            org.springframework.web.multipart.support.MissingServletRequestPartException.class,
            org.springframework.web.bind.MissingServletRequestParameterException.class,
            org.springframework.web.method.annotation.MethodArgumentTypeMismatchException.class})
    public ResponseEntity<Map<String, Object>> handleInvalidRequest(Exception ex) {
        return ResponseEntity.badRequest().body(Map.of("status", 400, "message", "Nội dung request không hợp lệ."));
    }

    @ExceptionHandler(HttpMediaTypeNotSupportedException.class)
    public ResponseEntity<Map<String,Object>> handleUnsupportedMediaType(HttpMediaTypeNotSupportedException ex) {
        return ResponseEntity.status(415).body(Map.of("status",415,"message","Content-Type không được hỗ trợ."));
    }

    @ExceptionHandler(com.youpass.backend.exception.business.UploadValidationException.class)
    public ResponseEntity<Map<String, Object>> handleUploadValidation(
            com.youpass.backend.exception.business.UploadValidationException ex) {
        return ResponseEntity.badRequest().body(Map.of("status", 400, "message", ex.getMessage(), "issues", ex.getIssues()));
    }

    @ExceptionHandler(org.springframework.web.multipart.MaxUploadSizeExceededException.class)
    public ResponseEntity<Map<String, Object>> handleUploadSize(Exception ex) {
        return ResponseEntity.status(413).body(Map.of("status", 413, "message", "File hoặc request vượt dung lượng cho phép."));
    }

    @ExceptionHandler(org.springframework.core.task.TaskRejectedException.class)
    public ResponseEntity<Map<String, Object>> handleExecutorRejection(Exception ex) {
        return ResponseEntity.status(503).body(Map.of("status", 503, "message", "Hệ thống đang bận, vui lòng thử lại sau."));
    }

    @ExceptionHandler(ResourceNotFoundException.class)
    public ResponseEntity<Map<String, Object>> handleResourceNotFound(ResourceNotFoundException ex) {
        Map<String, Object> body = new LinkedHashMap<>();
        body.put("timestamp", LocalDateTime.now());
        body.put("status", HttpStatus.NOT_FOUND.value());
        body.put("error", "Not Found");
        body.put("message", ex.getMessage());
        return ResponseEntity.status(HttpStatus.NOT_FOUND).body(body);
    }

    @ExceptionHandler(IllegalArgumentException.class)
    public ResponseEntity<Map<String, Object>> handleIllegalArgument(IllegalArgumentException ex) {
        Map<String, Object> body = new LinkedHashMap<>();
        body.put("timestamp", LocalDateTime.now());
        body.put("status", HttpStatus.BAD_REQUEST.value());
        body.put("error", "Bad Request");
        body.put("message", ex.getMessage());
        return ResponseEntity.status(HttpStatus.BAD_REQUEST).body(body);
    }

    @ExceptionHandler(InvalidCredentialException.class)
    public ResponseEntity<Map<String, Object>> handleCredentialException(InvalidCredentialException ex) {
        Map<String, Object> body = new LinkedHashMap<>();
        body.put("timestamp", LocalDateTime.now());
        body.put("status", HttpStatus.UNAUTHORIZED.value());
        body.put("error", "Unauthorized");
        body.put("message", ex.getMessage());
        return ResponseEntity.status(HttpStatus.UNAUTHORIZED).body(body);
    }

    @ExceptionHandler(EmailAlreadyExistException.class)
    public ResponseEntity<Map<String, Object>> handleEmailAlreadyExistException(EmailAlreadyExistException ex) {
        Map<String, Object> body = new LinkedHashMap<>();
        body.put("timestamp", LocalDateTime.now());
        body.put("status", HttpStatus.CONFLICT.value());
        body.put("error", "Conflict");
        body.put("message", ex.getMessage());
        return ResponseEntity.status(HttpStatus.CONFLICT).body(body);
    }

    @ExceptionHandler(AccessDeniedException.class)
    public ResponseEntity<Map<String, Object>> handleAccessDeniedException(AccessDeniedException ex) {
        Map<String, Object> body = new LinkedHashMap<>();
        body.put("timestamp", LocalDateTime.now());
        body.put("status", HttpStatus.FORBIDDEN.value());
        body.put("error", "Forbidden");
        body.put("message", "Access Denied: You do not have permission to access this resource");
        return ResponseEntity.status(HttpStatus.FORBIDDEN).body(body);
    }

    @ExceptionHandler(Exception.class)
    public ResponseEntity<Map<String, Object>> handleGeneralException(Exception ex) {
        Map<String, Object> body = new LinkedHashMap<>();
        body.put("timestamp", LocalDateTime.now());
        body.put("status", HttpStatus.INTERNAL_SERVER_ERROR.value());
        body.put("error", "Internal Server Error");
        body.put("message", ex.getMessage());
        return ResponseEntity.status(HttpStatus.INTERNAL_SERVER_ERROR).body(body);
    }

    @ExceptionHandler(TaskRejectException.class)
    public ResponseEntity<Map<String, Object>> handleTaskRejectException(TaskRejectException e) {
        Map<String, Object> body = new LinkedHashMap<>();
        body.put("timestamp", LocalDateTime.now());
        body.put("status", HttpStatus.TOO_MANY_REQUESTS.value());
        body.put("error", "Too many requests ");
        body.put("message", e.getMessage());
        return ResponseEntity.status(HttpStatus.TOO_MANY_REQUESTS).body(body);
    }
}
