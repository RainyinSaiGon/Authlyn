package com.authlyn.modules.platform.domain;

import java.time.Instant;
import java.util.Map;
import java.util.UUID;

import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.type.SqlTypes;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

/** One row of the append-only security audit log. */
@Entity
@Table(name = "audit_logs")
public class AuditLogEntity {

    @Id
    private UUID id;

    @Column(name = "org_id", updatable = false)
    private UUID orgId;

    @Column(name = "actor_user_id", updatable = false)
    private UUID actorUserId;

    @Column(name = "target_user_id", updatable = false)
    private UUID targetUserId;

    @Column(name = "event_type", nullable = false, updatable = false)
    private String eventType;

    @JdbcTypeCode(SqlTypes.JSON)
    @Column(name = "details", nullable = false, updatable = false)
    private Map<String, String> details;

    @Column(name = "created_at", nullable = false, updatable = false)
    private Instant createdAt;

    protected AuditLogEntity() {
    }

    public AuditLogEntity(UUID orgId, UUID actorUserId, UUID targetUserId, String eventType, Map<String, String> details) {
        this.id = UUID.randomUUID();
        this.orgId = orgId;
        this.actorUserId = actorUserId;
        this.targetUserId = targetUserId;
        this.eventType = eventType;
        this.details = Map.copyOf(details);
        this.createdAt = Instant.now();
    }

    public UUID getId() { return id; }
    public UUID getOrgId() { return orgId; }
    public UUID getActorUserId() { return actorUserId; }
    public UUID getTargetUserId() { return targetUserId; }
    public String getEventType() { return eventType; }
    public Map<String, String> getDetails() { return details; }
    public Instant getCreatedAt() { return createdAt; }
}
