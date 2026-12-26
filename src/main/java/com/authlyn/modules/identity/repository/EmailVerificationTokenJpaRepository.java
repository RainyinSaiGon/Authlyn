package com.authlyn.modules.identity.repository;

import java.time.Instant;
import java.util.Optional;
import java.util.UUID;

import org.springframework.data.jpa.repository.JpaRepository;

import com.authlyn.modules.identity.domain.EmailVerificationTokenEntity;

public interface EmailVerificationTokenJpaRepository extends JpaRepository<EmailVerificationTokenEntity, UUID> {

    Optional<EmailVerificationTokenEntity> findByTokenHash(String tokenHash);

    long countByUserIdAndIssuedAtAfter(UUID userId, Instant after);

    void deleteByUserId(UUID userId);
}
