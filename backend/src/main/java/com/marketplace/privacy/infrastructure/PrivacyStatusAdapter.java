package com.marketplace.privacy.infrastructure;

import com.marketplace.identity.application.ErasureStatus;
import com.marketplace.identity.application.PrivacyStatusPort;
import com.marketplace.privacy.domain.PrivacyRepository;
import com.marketplace.privacy.domain.PrivacyRequestType;
import java.util.Comparator;
import java.util.Optional;
import java.util.UUID;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Exposes the latest erasure request to the identity login flow.
 */
@Service
public class PrivacyStatusAdapter implements PrivacyStatusPort {

    private final PrivacyRepository repository;

    public PrivacyStatusAdapter(PrivacyRepository repository) {
        this.repository = repository;
    }

    @Override
    @Transactional(readOnly = true)
    public Optional<ErasureStatus> latestErasure(UUID userId) {
        return repository.findRequestsByUser(userId).stream()
                .filter(request -> request.type() == PrivacyRequestType.ERASURE)
                .max(Comparator.comparing(request -> request.requestedAt()))
                .map(request -> new ErasureStatus(request.id(), request.status().name(),
                        request.graceEndsAt(), request.deferralReason(), request.deferredUntil()));
    }
}
