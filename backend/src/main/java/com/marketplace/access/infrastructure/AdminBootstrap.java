package com.marketplace.access.infrastructure;

import com.marketplace.access.domain.AccessRepository;
import com.marketplace.identity.domain.IdentityRepository;
import com.marketplace.platform.domain.ClockPort;
import java.time.Instant;
import java.util.Optional;
import java.util.UUID;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.stereotype.Component;

/**
 * Seeds the first administrator from MARKETPLACE_BOOTSTRAP_ADMIN_EMAIL (FEAT-004 runbook).
 */
@Component
public class AdminBootstrap implements ApplicationRunner {

    private static final Logger LOG = LoggerFactory.getLogger(AdminBootstrap.class);

    private final IdentityRepository identity;
    private final AccessRepository access;
    private final ClockPort clock;
    private final String email;

    public AdminBootstrap(IdentityRepository identity, AccessRepository access, ClockPort clock,
            @Value("${marketplace.bootstrap-admin-email:}") String email) {
        this.identity = identity;
        this.access = access;
        this.clock = clock;
        this.email = email;
    }

    @Override
    public void run(ApplicationArguments args) {
        if (email == null || email.isBlank()) {
            return;
        }
        Optional<UUID> account = identity.findAccountByEmail(email.trim()).map(accountView -> accountView.id());
        if (account.isEmpty()) {
            LOG.warn("Bootstrap admin email has no registered account; register it first");
            return;
        }
        UUID id = account.get();
        if (access.hasRole(id, "ADMIN")) {
            return;
        }
        Instant now = clock.now();
        access.insertRole(id, "ADMIN", null, now);
        access.insertAudit(null, "SYSTEM", "ROLE_GRANTED", "USER", id, "{\"role\":\"ADMIN\",\"bootstrap\":true}",
                "bootstrap", now);
        LOG.info("Bootstrap admin role granted");
    }
}
