package com.authlyn.modules.webhook;

import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import org.springframework.data.domain.Limit;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.transaction.annotation.Transactional;

/** The updates each run in a transaction of their own: none is open while an event is being sent. */
interface WebhookDeliveryJpaRepository extends JpaRepository<WebhookDeliveryEntity, UUID> {

    Page<WebhookDeliveryEntity> findByWebhookIdOrderByCreatedAtDescId(UUID webhookId, Pageable pageable);

    Optional<WebhookDeliveryEntity> findFirstByWebhookIdOrderByCreatedAtDescId(UUID webhookId);

    interface Due {
        WebhookDeliveryEntity getDelivery();
        String getUrl();
    }

    /** Leaves out the deliveries of paused webhooks. They go out once the webhook is on again. */
    @Query("""
            SELECT d AS delivery, w.targetUrl AS url FROM WebhookDeliveryEntity d JOIN WebhookEntity w ON w.id = d.webhookId
            WHERE d.status = 'pending' AND d.nextAttemptAt <= :now AND w.enabled = true ORDER BY d.nextAttemptAt""")
    List<Due> findDue(@Param("now") Instant now, Limit limit);

    /** Returns 0 when another instance took it first. If this one stops halfway, it is due again at {@code retryAt}. */
    @Transactional
    @Modifying
    @Query("""
            UPDATE WebhookDeliveryEntity d SET d.attempts = d.attempts + 1, d.nextAttemptAt = :retryAt
            WHERE d.id = :id AND d.status = 'pending' AND d.nextAttemptAt = :dueAt AND d.attempts = :attempts""")
    int claim(@Param("id") UUID id, @Param("attempts") int attempts, @Param("dueAt") Instant dueAt,
              @Param("retryAt") Instant retryAt);

    @Transactional
    @Modifying
    @Query("""
            UPDATE WebhookDeliveryEntity d SET d.status = :status, d.responseStatus = :responseStatus, d.error = :error,
            d.nextAttemptAt = :nextAttemptAt, d.deliveredAt = :deliveredAt
            WHERE d.id = :id AND d.status = 'pending' AND d.attempts = :attempts""")
    void finish(@Param("id") UUID id, @Param("attempts") int attempts, @Param("status") String status,
                @Param("responseStatus") Integer responseStatus, @Param("error") String error,
                @Param("nextAttemptAt") Instant nextAttemptAt, @Param("deliveredAt") Instant deliveredAt);

    /** Returns 0 when it is still on its way. */
    @Transactional
    @Modifying
    @Query("""
            UPDATE WebhookDeliveryEntity d SET d.status = 'pending', d.attempts = 0, d.nextAttemptAt = :now
            WHERE d.id = :id AND d.status <> 'pending'""")
    int sendAgain(@Param("id") UUID id, @Param("now") Instant now);

    @Transactional
    @Modifying
    @Query("DELETE FROM WebhookDeliveryEntity d WHERE d.createdAt < :before")
    void deleteOlderThan(@Param("before") Instant before);
}
