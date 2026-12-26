package com.authlyn.modules.identity.service;

import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.authlyn.modules.identity.domain.SessionEntity;
import com.authlyn.modules.identity.dto.SessionResponse;
import com.authlyn.modules.identity.repository.SessionJpaRepository;
import com.authlyn.modules.platform.service.AuditLogService;

/** What signed-in users see and do with their own sessions. */
@Service
public class AccountSessionService {

    private final SessionJpaRepository sessionRepository;
    private final LogoutService logoutService;
    private final AuditLogService auditLogService;

    public AccountSessionService(SessionJpaRepository sessionRepository,
                                 LogoutService logoutService,
                                 AuditLogService auditLogService) {
        this.sessionRepository = sessionRepository;
        this.logoutService = logoutService;
        this.auditLogService = auditLogService;
    }

    /** The caller's active sessions: the current one first, then the most recently used. */
    @Transactional(readOnly = true)
    public List<SessionResponse> list(UUID userId, UUID currentSessionId) {
        return sessionRepository.findActiveByUserId(userId, Instant.now()).stream()
                .map(session -> new SessionResponse(session.getId(), session.getUserAgent(), session.getCreatedAt(),
                        session.getLastSeenAt(), session.getExpiresAt(), session.getId().equals(currentSessionId)))
                .sorted((a, b) -> Boolean.compare(b.current(), a.current()))
                .toList();
    }

    @Transactional
    public void revoke(UUID userId, UUID sessionId) {
        if (logoutService.revokeOwn(userId, sessionId)) {
            auditLogService.record(userId, userId, "session.revoked", Map.of("sessionId", sessionId.toString()));
        }
    }

    @Transactional
    public void revokeOthers(UUID userId, UUID currentSessionId) {
        for (SessionEntity session : sessionRepository.findActiveByUserId(userId, Instant.now())) {
            if (!session.getId().equals(currentSessionId)) {
                revoke(userId, session.getId());
            }
        }
    }
}
