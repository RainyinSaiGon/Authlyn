package com.authlyn.modules.webhook;

import java.time.Instant;
import java.util.List;
import java.util.UUID;

/** {@code lastStatus} is the status of its newest delivery, or null when there is none. */
public record WebhookResponse(UUID id, String url, List<String> events, boolean enabled, Instant createdAt, String lastStatus) {

    static WebhookResponse of(WebhookEntity webhook, String lastStatus) {
        return new WebhookResponse(webhook.getId(), webhook.getTargetUrl(), webhook.getEvents(), webhook.isEnabled(),
                webhook.getCreatedAt(), lastStatus);
    }
}
