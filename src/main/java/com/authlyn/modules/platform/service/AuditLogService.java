package com.authlyn.modules.platform.service;

import java.util.Collection;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import org.springframework.context.ApplicationEventPublisher;
import org.springframework.data.domain.Limit;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

import com.authlyn.modules.platform.domain.AuditLogEntity;
import com.authlyn.modules.platform.repository.AuditLogJpaRepository;

@Service
public class AuditLogService {

    private final AuditLogJpaRepository auditLogRepository;
    private final ApplicationEventPublisher events;

    public AuditLogService(AuditLogJpaRepository auditLogRepository, ApplicationEventPublisher events) {
        this.auditLogRepository = auditLogRepository;
        this.events = events;
    }

    /**
     * Records an event in the caller's transaction, so the action and its audit row commit or
     * fail together. Event types are listed in api-endpoints.md section 6A.8. The actor or target
     * may be null. Never put secrets or tokens in {@code details}: webhooks send them to other systems.
     */
    @Transactional(propagation = Propagation.MANDATORY)
    public void record(UUID actorUserId, UUID targetUserId, String eventType, Map<String, String> details) {
        save(new AuditLogEntity(null, actorUserId, targetUserId, eventType, details));
    }

    /** The newest events of these types about one user. */
    @Transactional(readOnly = true)
    public List<AuditLogEntity> newestAbout(UUID targetUserId, Collection<String> eventTypes, int limit) {
        return auditLogRepository.findByTargetUserIdAndEventTypeInOrderByCreatedAtDesc(
                targetUserId, eventTypes, Limit.of(limit));
    }

    /** Like {@link #record}, for an event inside an organization. */
    @Transactional(propagation = Propagation.MANDATORY)
    public void recordInOrganization(UUID orgId, UUID actorUserId, UUID targetUserId, String eventType,
                                     Map<String, String> details) {
        save(new AuditLogEntity(orgId, actorUserId, targetUserId, eventType, details));
    }

    /** Listeners run in the same transaction. */
    private void save(AuditLogEntity event) {
        auditLogRepository.save(event);
        events.publishEvent(event);
    }
}
