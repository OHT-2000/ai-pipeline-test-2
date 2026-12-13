package com.marketplace.platform.api;

import com.marketplace.platform.domain.DomainError;
import com.marketplace.platform.domain.Result;
import com.marketplace.platform.infrastructure.web.ProblemDetailsFactory;
import jakarta.servlet.http.HttpServletRequest;
import org.springframework.http.ResponseEntity;

/**
 * Translates a use case {@link Result} into an HTTP response (RULE-104, AC-004).
 *
 * <p>Controllers never throw for expected business outcomes and never hand-build error bodies.
 */
public final class ResultHttpMapper {

    private ResultHttpMapper() {
    }

    /**
     * Maps a result to a response entity.
     *
     * @param result use case result
     * @param request current request
     * @param problems problem document factory
     * @param <T> success payload type
     * @return response entity carrying the value or the problem document
     */
    public static <T> ResponseEntity<?> toResponse(Result<T> result, HttpServletRequest request,
            ProblemDetailsFactory problems) {
        if (result instanceof Result.Ok<?> ok) {
            return ResponseEntity.ok(ok.value());
        }
        DomainError error = result.failure().orElseThrow();
        return problems.response(error, request);
    }
}
