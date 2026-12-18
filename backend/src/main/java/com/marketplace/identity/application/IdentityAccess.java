package com.marketplace.identity.application;

import com.marketplace.identity.domain.IdentityRepository;
import java.time.Instant;
import java.util.Optional;
import java.util.UUID;
import org.springframework.modulith.NamedInterface;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Narrow identity operations used by other modules (FR-109, AC-161).
 */
@NamedInterface("identity")
@Service
public class IdentityAccess {

    private final IdentityRepository repository;

    public IdentityAccess(IdentityRepository repository) {
        this.repository = repository;
    }

    /**
     * Finds an account id by normalized email.
     *
     * @param email normalized email
     * @return the account id when registered
     */
    @Transactional(readOnly = true)
    public Optional<UUID> findAccountIdByEmail(String email) {
        return repository.findAccountByEmail(email).map(account -> account.id());
    }

    /**
     * Revokes every refresh token for an account.
     *
     * @param userId account id
     * @param now revocation time
     */
    @Transactional
    public void revokeAllRefreshTokens(UUID userId, Instant now) {
        repository.revokeAllRefreshTokens(userId, now);
    }
}
