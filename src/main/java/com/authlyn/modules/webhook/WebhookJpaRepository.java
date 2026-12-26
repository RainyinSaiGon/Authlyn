package com.authlyn.modules.webhook;

import java.util.List;
import java.util.UUID;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;

import jakarta.persistence.LockModeType;

interface WebhookJpaRepository extends JpaRepository<WebhookEntity, UUID> {

    List<WebhookEntity> findAllByOrderByCreatedAtAsc();

    /** Locked, so a webhook can't be deleted while an event for it is being saved, which would fail that event's action. */
    @Lock(LockModeType.PESSIMISTIC_READ)
    List<WebhookEntity> findByEnabledTrue();
}
