package com.authlyn.modules.webhook;

import java.time.Instant;
import java.util.List;
import java.util.UUID;

import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.type.SqlTypes;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

/** An address that is told about the chosen kinds of events. */
@Entity
@Table(name = "webhooks")
class WebhookEntity {

    @Id
    private UUID id;

    @Column(name = "target_url", nullable = false, columnDefinition = "TEXT")
    private String targetUrl;

    @JdbcTypeCode(SqlTypes.JSON)
    @Column(name = "events", nullable = false)
    private List<String> events;

    @Column(name = "enabled", nullable = false)
    private boolean enabled;

    @Column(name = "created_at", nullable = false, updatable = false)
    private Instant createdAt;

    @Column(name = "updated_at", nullable = false)
    private Instant updatedAt;

    protected WebhookEntity() {
    }

    WebhookEntity(WebhookRequest request) {
        this.id = UUID.randomUUID();
        this.createdAt = Instant.now();
        change(request);
    }

    final void change(WebhookRequest request) {
        this.targetUrl = request.url();
        this.events = request.events().stream().sorted().toList();
        this.enabled = request.enabled();
        this.updatedAt = Instant.now();
    }

    /** {@code events} holds groups such as {@code user.*}; the group of {@code user.created} is {@code user}. */
    boolean wants(String eventType) {
        return events.contains(eventType.substring(0, eventType.indexOf('.')) + ".*");
    }

    UUID getId() { return id; }
    String getTargetUrl() { return targetUrl; }
    List<String> getEvents() { return events; }
    boolean isEnabled() { return enabled; }
    Instant getCreatedAt() { return createdAt; }
}
