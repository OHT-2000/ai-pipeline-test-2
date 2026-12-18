package com.marketplace.privacy.application;

import com.marketplace.identity.application.CurrentUser;
import com.marketplace.platform.domain.ClockPort;
import com.marketplace.platform.domain.Result;
import com.marketplace.privacy.api.PrivacyViews;
import com.marketplace.privacy.domain.PrivacyRepository;
import java.time.Instant;
import java.util.List;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Lists the authenticated owner's privacy requests (FR-1303, FR-1304).
 */
@Service
public class ListOwnPrivacyRequests {

    private final PrivacyRepository repository;
    private final ClockPort clock;

    public ListOwnPrivacyRequests(PrivacyRepository repository, ClockPort clock) {
        this.repository = repository;
        this.clock = clock;
    }

    /**
     * Returns owner-safe request metadata.
     *
     * @param actor authenticated owner
     * @return requests ordered newest first
     */
    @Transactional(readOnly = true)
    public Result<List<PrivacyViews.Request>> execute(CurrentUser actor) {
        Instant now = clock.now();
        List<PrivacyViews.Request> views = repository.findRequestsByUser(actor.id()).stream()
                .map(request -> PrivacyViews.Request.from(request, now))
                .toList();
        return Result.ok(views);
    }
}
