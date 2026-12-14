package com.marketplace.identity.infrastructure;

import com.marketplace.identity.application.ResetMailPort;
import java.util.concurrent.atomic.AtomicReference;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;

/**
 * Local mail stub (A-10). The token is logged for the developer instead of being emailed.
 */
@Component
public class MailStub implements ResetMailPort {

    private static final Logger LOG = LoggerFactory.getLogger(MailStub.class);
    private final AtomicReference<String> lastToken = new AtomicReference<>();

    @Override
    public void passwordReset(String email, String token) {
        lastToken.set(token);
        LOG.info("mail_stub password_reset token={}", token);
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
