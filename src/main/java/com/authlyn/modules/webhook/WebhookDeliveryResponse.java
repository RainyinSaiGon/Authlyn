package com.authlyn.modules.webhook;

import java.time.Instant;
import java.util.Map;
import java.util.UUID;

public record WebhookDeliveryResponse(
        UUID id,
        String eventType,
        Map<String, Object> payload,
        String status,
        int attempts,
        Integer responseStatus,
        String error,
        Instant createdAt,
        Instant nextAttemptAt,
        Instant deliveredAt
) {
    static WebhookDeliveryResponse of(WebhookDeliveryEntity d) {
        return new WebhookDeliveryResponse(d.getId(), d.getEventType(), d.getPayload(), d.getStatus(), d.getAttempts(),
                d.getResponseStatus(), d.getError(), d.getCreatedAt(), d.getNextAttemptAt(), d.getDeliveredAt());
    }
}
