package com.marketplace.platform.infrastructure.web;

import com.marketplace.platform.domain.DomainError;
import com.marketplace.platform.domain.ErrorCode;
import com.marketplace.platform.domain.FieldViolation;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.io.IOException;
import java.util.List;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.context.MessageSourceResolvable;
import org.springframework.dao.DataAccessResourceFailureException;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ProblemDetail;
import org.springframework.http.ResponseEntity;
import org.springframework.http.converter.HttpMessageNotReadableException;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.web.HttpMediaTypeNotAcceptableException;
import org.springframework.validation.BindException;
import org.springframework.validation.FieldError;
import org.springframework.web.HttpMediaTypeNotSupportedException;
import org.springframework.web.HttpRequestMethodNotSupportedException;
import org.springframework.web.bind.MethodArgumentNotValidException;
import org.springframework.web.bind.MissingServletRequestParameterException;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;
import org.springframework.web.method.annotation.HandlerMethodValidationException;
import org.springframework.web.method.annotation.MethodArgumentTypeMismatchException;
import org.springframework.web.multipart.MaxUploadSizeExceededException;
import org.springframework.web.servlet.NoHandlerFoundException;
import org.springframework.web.servlet.resource.NoResourceFoundException;

/**
 * Translates framework and infrastructure failures into the uniform problem document (RULE-101).
 *
 * <p>Controllers never build error bodies themselves; expected business failures arrive through
 * {@code Result.Err} and are mapped by the controller with {@link ProblemDetailsFactory}.
 */
@RestControllerAdvice
public class GlobalExceptionHandler {

    private static final Logger LOG = LoggerFactory.getLogger(GlobalExceptionHandler.class);

    private final ProblemDetailsFactory problems;
    private final tools.jackson.databind.ObjectMapper objectMapper;

    public GlobalExceptionHandler(ProblemDetailsFactory problems, tools.jackson.databind.ObjectMapper objectMapper) {
        this.problems = problems;
        this.objectMapper = objectMapper;
    }

    @ExceptionHandler(HttpMediaTypeNotAcceptableException.class)
    public void handleNotAcceptable(HttpMediaTypeNotAcceptableException ex, HttpServletRequest request,
            HttpServletResponse response) throws IOException {
        DomainError error = DomainError.validation("Accept header is not supported",
                List.of(new FieldViolation("Accept", "must accept application/json")));
        ProblemDetail problem = problems.document(error, CorrelationIdFilter.current(request));
        problem.setStatus(HttpStatus.NOT_ACCEPTABLE.value());
        problem.setTitle("Not acceptable");
        response.setStatus(HttpStatus.NOT_ACCEPTABLE.value());
        response.setContentType(MediaType.APPLICATION_PROBLEM_JSON_VALUE);
        objectMapper.writeValue(response.getOutputStream(), problem);
    }

    @ExceptionHandler(MethodArgumentNotValidException.class)
    public ResponseEntity<ProblemDetail> handleBodyValidation(MethodArgumentNotValidException ex,
            HttpServletRequest request) {
        List<FieldViolation> violations = ex.getBindingResult().getFieldErrors().stream()
                .map(GlobalExceptionHandler::toViolation)
                .toList();
        return problems.response(DomainError.validation("Request validation failed", violations), request);
    }

    @ExceptionHandler(HandlerMethodValidationException.class)
    public ResponseEntity<ProblemDetail> handleParameterValidation(HandlerMethodValidationException ex,
            HttpServletRequest request) {
        List<FieldViolation> violations = ex.getAllErrors().stream()
                .map(error -> new FieldViolation(fieldOf(error), messageOf(error)))
                .toList();
        return problems.response(DomainError.validation("Request validation failed", violations), request);
    }

    @ExceptionHandler(HttpMessageNotReadableException.class)
    public ResponseEntity<ProblemDetail> handleUnreadableBody(HttpMessageNotReadableException ex,
            HttpServletRequest request) {
        if (hasCause(ex, PayloadSizeLimitFilter.PayloadTooLargeException.class)) {
            return payloadTooLarge(request);
        }
        return problems.response(
                DomainError.validation("Request body is missing or malformed",
                        List.of(new FieldViolation("body", "must be valid JSON matching the contract"))),
                request);
    }

    @ExceptionHandler(PayloadSizeLimitFilter.PayloadTooLargeException.class)
    public ResponseEntity<ProblemDetail> handleStreamedPayloadTooLarge(
            PayloadSizeLimitFilter.PayloadTooLargeException ex, HttpServletRequest request) {
        return payloadTooLarge(request);
    }

    @ExceptionHandler(HttpMediaTypeNotSupportedException.class)
    public ResponseEntity<ProblemDetail> handleUnsupportedMediaType(HttpMediaTypeNotSupportedException ex,
            HttpServletRequest request) {
        return problems.response(
                DomainError.validation("Request content type is not supported",
                        List.of(new FieldViolation("body", "must use application/json"))),
                request);
    }

    @ExceptionHandler(MissingServletRequestParameterException.class)
    public ResponseEntity<ProblemDetail> handleMissingParameter(MissingServletRequestParameterException ex,
            HttpServletRequest request) {
        return problems.response(
                DomainError.validation("Request parameter is required",
                        List.of(new FieldViolation(ex.getParameterName(), "is required"))),
                request);
    }

    @ExceptionHandler(MethodArgumentTypeMismatchException.class)
    public ResponseEntity<ProblemDetail> handleTypeMismatch(MethodArgumentTypeMismatchException ex,
            HttpServletRequest request) {
        return problems.response(
                DomainError.validation("Request parameter has an invalid value",
                        List.of(new FieldViolation(ex.getName(), "has an invalid type or format"))),
                request);
    }

    @ExceptionHandler(BindException.class)
    public ResponseEntity<ProblemDetail> handleBinding(BindException ex, HttpServletRequest request) {
        List<FieldViolation> violations = ex.getBindingResult().getFieldErrors().stream()
                .map(GlobalExceptionHandler::toViolation)
                .toList();
        if (violations.isEmpty()) {
            violations = List.of(new FieldViolation("request", "contains invalid parameters"));
        }
        return problems.response(DomainError.validation("Request binding failed", violations), request);
    }

    @ExceptionHandler({NoHandlerFoundException.class, NoResourceFoundException.class})
    public ResponseEntity<ProblemDetail> handleNotFound(Exception ex, HttpServletRequest request) {
        return problems.response(
                DomainError.of(ErrorCode.MARKETPLACE_NOT_FOUND, "The requested resource was not found"), request);
    }

    @ExceptionHandler(HttpRequestMethodNotSupportedException.class)
    public ResponseEntity<ProblemDetail> handleMethodNotAllowed(HttpRequestMethodNotSupportedException ex,
            HttpServletRequest request) {
        return problems.response(
                DomainError.of(ErrorCode.MARKETPLACE_METHOD_NOT_ALLOWED, "HTTP method is not supported for this path"),
                request);
    }

    @ExceptionHandler(MaxUploadSizeExceededException.class)
    public ResponseEntity<ProblemDetail> handlePayloadTooLarge(MaxUploadSizeExceededException ex,
            HttpServletRequest request) {
        return problems.response(
                DomainError.of(ErrorCode.MARKETPLACE_PAYLOAD_TOO_LARGE, "Request body exceeds the configured limit"),
                request);
    }

    @ExceptionHandler(AccessDeniedException.class)
    public ResponseEntity<ProblemDetail> handleAccessDenied(AccessDeniedException ex, HttpServletRequest request) {
        return problems.response(
                DomainError.of(ErrorCode.MARKETPLACE_FORBIDDEN, "You do not have permission to perform this action"),
                request);
    }

    @ExceptionHandler(DataAccessResourceFailureException.class)
    public ResponseEntity<ProblemDetail> handleDependencyUnavailable(DataAccessResourceFailureException ex,
            HttpServletRequest request) {
        LOG.warn("Dependency unavailable", ex);
        return problems.response(
                DomainError.of(ErrorCode.MARKETPLACE_DEPENDENCY_UNAVAILABLE, "A required dependency is unavailable"),
                request);
    }

    @ExceptionHandler(Exception.class)
    public ResponseEntity<ProblemDetail> handleUnexpected(Exception ex, HttpServletRequest request) {
        LOG.error("Unhandled exception", ex);
        return problems.response(
                DomainError.of(ErrorCode.MARKETPLACE_INTERNAL_ERROR, "An unexpected error occurred"), request);
    }

    private ResponseEntity<ProblemDetail> payloadTooLarge(HttpServletRequest request) {
        return problems.response(
                DomainError.of(ErrorCode.MARKETPLACE_PAYLOAD_TOO_LARGE, "Request body exceeds the configured limit"),
                request);
    }

    private static boolean hasCause(Throwable throwable, Class<? extends Throwable> type) {
        Throwable current = throwable;
        while (current != null) {
            if (type.isInstance(current)) {
                return true;
            }
            current = current.getCause();
        }
        return false;
    }

    private static FieldViolation toViolation(FieldError error) {
        String message = error.getDefaultMessage() == null ? "is invalid" : error.getDefaultMessage();
        return new FieldViolation(error.getField(), message);
    }

    private static String fieldOf(MessageSourceResolvable error) {
        return error instanceof FieldError fieldError ? fieldError.getField() : "request";
    }

    private static String messageOf(MessageSourceResolvable error) {
        return error.getDefaultMessage() == null ? "is invalid" : error.getDefaultMessage();
    }
}
