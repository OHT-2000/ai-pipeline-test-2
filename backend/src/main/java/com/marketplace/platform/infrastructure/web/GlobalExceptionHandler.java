package com.marketplace.platform.infrastructure.web;

import com.marketplace.platform.domain.DomainError;
import com.marketplace.platform.domain.ErrorCode;
import com.marketplace.platform.domain.FieldViolation;
import jakarta.servlet.http.HttpServletRequest;
import java.util.List;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.context.MessageSourceResolvable;
import org.springframework.dao.DataAccessResourceFailureException;
import org.springframework.http.ProblemDetail;
import org.springframework.http.ResponseEntity;
import org.springframework.http.converter.HttpMessageNotReadableException;
import org.springframework.validation.FieldError;
import org.springframework.web.HttpRequestMethodNotSupportedException;
import org.springframework.web.bind.MethodArgumentNotValidException;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;
import org.springframework.web.method.annotation.HandlerMethodValidationException;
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

    public GlobalExceptionHandler(ProblemDetailsFactory problems) {
        this.problems = problems;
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
        return problems.response(
                DomainError.validation("Request body is missing or malformed",
                        List.of(new FieldViolation("body", "must be valid JSON matching the contract"))),
                request);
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
