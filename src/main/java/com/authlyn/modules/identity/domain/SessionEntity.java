package com.authlyn.modules.identity.domain;

import java.time.Duration;
import java.time.Instant;
import java.util.UUID;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

@Entity
@Table(name = "sessions")
public class SessionEntity {

    private static final int MAX_USER_AGENT_LENGTH = 512;

    @Id
    private UUID id;

    @Column(name = "user_id", nullable = false)
    private UUID userId;

    @Column(name = "user_agent")
    private String userAgent;

    @Column(name = "trusted", nullable = false)
    private boolean trusted = false;

    @Column(name = "created_at", nullable = false, updatable = false)
    private Instant createdAt;

    @Column(name = "last_seen_at", nullable = false)
    private Instant lastSeenAt;

    @Column(name = "revoked_at")
    private Instant revokedAt;

    @Column(name = "expires_at")
    private Instant expiresAt;

    @Column(name = "revoke_reason")
    private String revokeReason;

    @Column(name = "sign_in_method", updatable = false)
    private SignInMethod signInMethod;

    @Column(name = "browser_token_hash", unique = true, updatable = false)
    private String browserTokenHash;

    @Column(name = "multi_factor", nullable = false, updatable = false)
    private boolean multiFactor = false;

    /** A new session that starts now. */
    public static SessionEntity start(UUID userId, String userAgent, SignInMethod signInMethod, Duration lifetime) {
        Instant now = Instant.now();
        SessionEntity session = new SessionEntity();
        session.setId(UUID.randomUUID());
        session.setUserId(userId);
        session.setUserAgent(userAgent);
        session.setCreatedAt(now);
        session.setLastSeenAt(now);
        session.setExpiresAt(now.plus(lifetime));
        session.signInMethod = signInMethod;
        return session;
    }

    public boolean isActive() {
        return revokedAt == null && expiresAt != null && expiresAt.isAfter(Instant.now());
    }

    public UUID getId() { return id; }
    public void setId(UUID id) { this.id = id; }

    public UUID getUserId() { return userId; }
    public void setUserId(UUID userId) { this.userId = userId; }

    public String getUserAgent() { return userAgent; }
    /** The header is client-controlled, so its length is capped. */
    public void setUserAgent(String userAgent) {
        this.userAgent = userAgent != null && userAgent.length() > MAX_USER_AGENT_LENGTH
                ? userAgent.substring(0, MAX_USER_AGENT_LENGTH)
                : userAgent;
    }

    public boolean isTrusted() { return trusted; }
    public void setTrusted(boolean trusted) { this.trusted = trusted; }

    public Instant getCreatedAt() { return createdAt; }
    public void setCreatedAt(Instant createdAt) { this.createdAt = createdAt; }

    public Instant getLastSeenAt() { return lastSeenAt; }
    public void setLastSeenAt(Instant lastSeenAt) { this.lastSeenAt = lastSeenAt; }

    public Instant getRevokedAt() { return revokedAt; }
    public void setRevokedAt(Instant revokedAt) { this.revokedAt = revokedAt; }

    public Instant getExpiresAt() { return expiresAt; }
    public void setExpiresAt(Instant expiresAt) { this.expiresAt = expiresAt; }

    public String getRevokeReason() { return revokeReason; }
    public void setRevokeReason(String revokeReason) { this.revokeReason = revokeReason; }

    /** Null for sessions started before it was recorded. */
    public SignInMethod getSignInMethod() { return signInMethod; }

    /** Whether the user also passed the second step of two-step sign-in. */
    public boolean isMultiFactor() { return multiFactor; }
    public void setMultiFactor(boolean multiFactor) { this.multiFactor = multiFactor; }

    /** SHA-256 of the cookie that signs the browser in to other applications; null for most sessions. */
    public String getBrowserTokenHash() { return browserTokenHash; }
    public void setBrowserTokenHash(String browserTokenHash) { this.browserTokenHash = browserTokenHash; }
}
