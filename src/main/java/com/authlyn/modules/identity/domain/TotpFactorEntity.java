package com.authlyn.modules.identity.domain;

import java.time.Instant;
import java.util.UUID;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

/** A user's authenticator app. Sign-in asks for its codes once it is confirmed. */
@Entity
@Table(name = "mfa_totp_factors")
public class TotpFactorEntity {

    @Id
    @Column(name = "user_id")
    private UUID userId;

    @Column(name = "encrypted_secret", nullable = false)
    private String encryptedSecret;

    @Column(name = "created_at", nullable = false)
    private Instant createdAt;

    @Column(name = "confirmed_at")
    private Instant confirmedAt;

    @Column(name = "last_used_step")
    private Long lastUsedStep;

    protected TotpFactorEntity() {
    }

    public TotpFactorEntity(UUID userId, String encryptedSecret) {
        this.userId = userId;
        this.encryptedSecret = encryptedSecret;
        this.createdAt = Instant.now();
    }

    public void confirm(long usedStep) {
        this.confirmedAt = Instant.now();
        this.lastUsedStep = usedStep;
    }

    public UUID getUserId() { return userId; }
    public String getEncryptedSecret() { return encryptedSecret; }
    public Instant getConfirmedAt() { return confirmedAt; }
}
