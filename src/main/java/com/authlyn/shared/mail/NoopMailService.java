package com.authlyn.shared.mail;

import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.stereotype.Service;

/** Sends nothing. Used until {@code authlyn.mail.enabled} is true. */
@Service
@ConditionalOnProperty(name = "authlyn.mail.enabled", havingValue = "false", matchIfMissing = true)
public class NoopMailService implements MailService {

    @Override
    public void send(MailMessage message) {
        // Intentionally blank.
    }
}
