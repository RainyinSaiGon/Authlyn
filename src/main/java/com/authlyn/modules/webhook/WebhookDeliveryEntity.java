package com.authlyn.modules.webhook;

import java.time.Instant;
import java.util.Map;
import java.util.UUID;

import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.type.SqlTypes;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

/** One event on its way to one webhook. Its id stays the same when it is sent again, so receivers can spot repeats. */
@Entity
@Table(name = "webhook_deliveries")
public class WebhookDeliveryEntity {

    static final String PENDING = "pending";
    static final String DELIVERED = "delivered";
    static final String FAILED = "failed";

    @Id
    private UUID id;

    @Column(name = "webhook_id", nullable = false, updatable = false)
    private UUID webhookId;

    @Column(name = "event_type", nullable = false, updatable = false, length = 120)
    private String eventType;

    @JdbcTypeCode(SqlTypes.JSON)
    @Column(name = "payload", nullable = false, updatable = false)
    private Map<String, Object> payload;

    @Column(name = "status", nullable = false, length = 24)
    private String status;

    @Column(name = "attempts", nullable = false)
    private int attempts;

    @Column(name = "next_attempt_at")
    private Instant nextAttemptAt;

    @Column(name = "response_status")
    private Integer responseStatus;

    @Column(name = "error", length = 40)
    private String error;

    @Column(name = "created_at", nullable = false, updatable = false)
    private Instant createdAt;

    @Column(name = "delivered_at")
    private Instant deliveredAt;

    protected WebhookDeliveryEntity() {
    }

    WebhookDeliveryEntity(UUID webhookId, String eventType, Instant occurredAt, Map<String, Object> payload) {
        this.id = UUID.randomUUID();
        this.webhookId = webhookId;
        this.eventType = eventType;
        this.payload = payload;
        this.status = PENDING;
        this.createdAt = occurredAt;
        this.nextAttemptAt = occurredAt;
    }

    UUID getId() { return id; }
    UUID getWebhookId() { return webhookId; }
    String getEventType() { return eventType; }
    Map<String, Object> getPayload() { return payload; }
    String getStatus() { return status; }
    int getAttempts() { return attempts; }
    Instant getNextAttemptAt() { return nextAttemptAt; }
    Integer getResponseStatus() { return responseStatus; }
    String getError() { return error; }
    Instant getCreatedAt() { return createdAt; }
    Instant getDeliveredAt() { return deliveredAt; }
}
