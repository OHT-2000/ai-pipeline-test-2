package com.marketplace.marketing.api;

import com.marketplace.marketing.application.BannerService;
import com.marketplace.platform.api.ResultHttpMapper;
import com.marketplace.platform.domain.Result;
import com.marketplace.platform.infrastructure.web.ProblemDetailsFactory;
import jakarta.servlet.http.HttpServletRequest;
import java.net.URI;
import java.util.UUID;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/**
 * Anonymous banner serving and aggregate measurement endpoints (contracts/api-v1.md §12).
 */
@RestController
@RequestMapping("/api/v1/banners")
public class BannerController {

    private final BannerService banners;
    private final ProblemDetailsFactory problems;

    public BannerController(BannerService banners, ProblemDetailsFactory problems) {
        this.banners = banners;
        this.problems = problems;
    }

    @GetMapping
    public ResponseEntity<?> list(@RequestParam(required = false) String slot,
            HttpServletRequest request) {
        return ResultHttpMapper.toResponse(banners.listServing(slot), request, problems);
    }

    @PostMapping("/{id}/impression")
    public ResponseEntity<?> impression(@PathVariable UUID id, HttpServletRequest request) {
        Result<Boolean> result = banners.recordImpression(id);
        if (!result.isOk()) {
            return problems.response(result.failure().orElseThrow(), request);
        }
        return ResponseEntity.noContent().build();
    }

    @GetMapping("/{id}/click")
    public ResponseEntity<?> click(@PathVariable UUID id, HttpServletRequest request) {
        Result<String> result = banners.recordClick(id);
        if (!result.isOk()) {
            return problems.response(result.failure().orElseThrow(), request);
        }
        return ResponseEntity.status(HttpStatus.FOUND)
                .location(URI.create(result.successValue().orElseThrow()))
                .build();
    }
}
