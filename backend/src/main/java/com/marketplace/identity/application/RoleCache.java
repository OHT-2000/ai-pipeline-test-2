package com.marketplace.identity.application;

import com.marketplace.identity.domain.IdentityRepository;
import com.marketplace.platform.domain.ClockPort;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import org.springframework.modulith.NamedInterface;
import org.springframework.stereotype.Component;

/**
 * Resolves effective roles with the 60 s cache from RULE-401.
 */
@Component
@NamedInterface("identity")
public class RoleCache {

    static final Duration TTL = Duration.ofSeconds(60);

    private final IdentityRepository repository;
    private final ClockPort clock;
    private final Map<UUID, Entry> entries = new ConcurrentHashMap<>();

    public RoleCache(IdentityRepository repository, ClockPort clock) {
        this.repository = repository;
        this.clock = clock;
    }

    /**
     * Returns the effective roles for an account, loading them when the cached entry is stale.
     *
     * @param userId account id
     * @return USER followed by stored roles in stable order
     */
    public List<String> effectiveRoles(UUID userId) {
        Instant now = clock.now();
        Entry entry = entries.get(userId);
        if (entry != null && entry.expiresAt().isAfter(now)) {
            return entry.roles();
        }
        List<String> roles = new ArrayList<>();
        roles.add("USER");
        for (String role : repository.findRoles(userId)) {
            if (!roles.contains(role)) {
                roles.add(role);
            }
        }
        List<String> copy = List.copyOf(roles);
        entries.put(userId, new Entry(copy, now.plus(TTL)));
        return copy;
    }

    /**
     * Drops a cached entry after a role write.
     *
     * @param userId account id
     */
    public void invalidate(UUID userId) {
        entries.remove(userId);
    }

    private record Entry(List<String> roles, Instant expiresAt) {
    }
}
