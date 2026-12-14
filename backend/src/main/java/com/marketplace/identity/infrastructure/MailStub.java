package com.marketplace.identity.infrastructure;

import com.marketplace.identity.application.ResetMailPort;
import java.util.concurrent.atomic.AtomicReference;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.core.env.Environment;
import org.springframework.core.env.Profiles;
import org.springframework.stereotype.Component;

/**
 * Local mail stub (A-10). It keeps the last token for local tests and logs the
 * reset link only when the {@code local} profile is active.
 */
@Component
public class MailStub implements ResetMailPort {

    private static final Logger LOG = LoggerFactory.getLogger(MailStub.class);
    private final AtomicReference<String> lastToken = new AtomicReference<>();
    private final Environment environment;

    public MailStub(Environment environment) {
        this.environment = environment;
    }

    @Override
    public void passwordReset(String email, String token) {
        lastToken.set(token);
        if (environment.acceptsProfiles(Profiles.of("local"))) {
            LOG.info("mail_stub password_reset link=/reset-password?token={}", token);
        } else {
            LOG.info("mail_stub password_reset queued");
        }
    }

    /**
     * Returns the most recently generated reset token for local verification.
     *
     * @return raw token, or null before any request
     */
    public String lastToken() {
        return lastToken.get();
    }
}
