package com.authlyn.modules.identity.service;

import java.util.Comparator;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Stream;

import org.springframework.data.domain.Limit;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.authlyn.modules.identity.dto.SecurityEventResponse;
import com.authlyn.modules.identity.repository.SessionJpaRepository;
import com.authlyn.modules.platform.service.AuditLogService;

/** What happened to a user's own account lately: sign-ins, plus the audit events users may see. */
@Service
public class SecurityEventService {

    private static final int NEWEST = 20;

    /** Named one by one, so a new kind of audit event stays private until someone decides otherwise. */
    private static final Set<String> SHOWN_TO_USERS = Set.of(
            "session.revoked", "session.admin_revoked", "session.refresh_reuse_detected",
            "oauth.refresh_reuse_detected", "oauth.grant_revoked",
            "user.password_changed", "user.password_reset", "user.email_verified",
            "user.profile_updated", "user.platform_admin_granted",
            "mfa.totp_enrolled", "mfa.totp_removed", "mfa.admin_removed",
            "mfa.recovery_code_used", "mfa.recovery_codes_replaced",
            "api_key.created", "api_key.revoked", "api_key.admin_revoked");

    private final SessionJpaRepository sessionRepository;
    private final AuditLogService auditLogService;

    public SecurityEventService(SessionJpaRepository sessionRepository, AuditLogService auditLogService) {
        this.sessionRepository = sessionRepository;
        this.auditLogService = auditLogService;
    }

    @Transactional(readOnly = true)
    public List<SecurityEventResponse> newest(UUID userId) {
        Stream<SecurityEventResponse> signIns = sessionRepository
                .findByUserIdOrderByCreatedAtDesc(userId, Limit.of(NEWEST)).stream()
                .map(s -> new SecurityEventResponse(s.getId(), "session.started", s.getUserAgent(), s.getCreatedAt()));
        Stream<SecurityEventResponse> audited = auditLogService.newestAbout(userId, SHOWN_TO_USERS, NEWEST).stream()
                .map(e -> new SecurityEventResponse(e.getId(), e.getEventType(), null, e.getCreatedAt()));
        return Stream.concat(signIns, audited)
                .sorted(Comparator.comparing(SecurityEventResponse::createdAt).reversed())
                .limit(NEWEST)
                .toList();
    }
}
