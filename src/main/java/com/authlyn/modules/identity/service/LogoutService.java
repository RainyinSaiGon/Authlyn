package com.authlyn.modules.identity.service;

import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

import com.authlyn.modules.identity.domain.SessionEntity;
import com.authlyn.modules.identity.repository.RefreshTokenJpaRepository;
import com.authlyn.modules.identity.repository.SessionJpaRepository;
import com.authlyn.shared.security.state.RedisSessionStateService;

@Service
public class LogoutService {

    private final SessionJpaRepository sessionRepository;
    private final RefreshTokenJpaRepository refreshTokenRepository;
    private final RedisSessionStateService redisSessionStateService;

    public LogoutService(SessionJpaRepository sessionRepository,
                         RefreshTokenJpaRepository refreshTokenRepository,
                         RedisSessionStateService redisSessionStateService) {
        this.sessionRepository = sessionRepository;
        this.refreshTokenRepository = refreshTokenRepository;
        this.redisSessionStateService = redisSessionStateService;
    }

    @Transactional
    public void logout(UUID userId, UUID sessionId) {
        SessionEntity session = sessionRepository.findById(sessionId)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Session not found"));

        if (!userId.equals(session.getUserId())) {
            throw new ResponseStatusException(HttpStatus.NOT_FOUND, "Session not found");
        }

        revoke(session, "user_logout");
    }

    /**
     * Revokes one of the user's own sessions. Returns false if it was already revoked. A session of
     * another user is reported as not found.
     */
    @Transactional
    public boolean revokeOwn(UUID userId, UUID sessionId) {
        SessionEntity session = sessionRepository.findById(sessionId)
                .filter(s -> userId.equals(s.getUserId()))
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Session not found"));
        if (session.getRevokedAt() != null) {
            return false;
        }
        revoke(session, "user_revoked");
        return true;
    }

    /** Revokes the user's active sessions except the one to keep. */
    @Transactional
    public void logoutOthers(UUID userId, UUID keptSessionId, String reason) {
        for (SessionEntity session : sessionRepository.findActiveByUserId(userId, Instant.now())) {
            if (!session.getId().equals(keptSessionId)) {
                revoke(session, reason);
            }
        }
    }

    /**
     * Revokes any session on behalf of an administrator. Returns the session if this call revoked
     * it, or empty if it was already revoked.
     */
    @Transactional
    public Optional<SessionEntity> revokeAsAdmin(UUID sessionId) {
        SessionEntity session = sessionRepository.findById(sessionId)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Session not found"));
        if (session.getRevokedAt() != null) {
            return Optional.empty();
        }
        revoke(session, "admin_revoked");
        return Optional.of(session);
    }

    private void revoke(SessionEntity session, String reason) {
        Instant now = Instant.now();
        redisSessionStateService.revokeSession(session.getId(), session.getExpiresAt(), reason);
        sessionRepository.revoke(session.getId(), now, reason);
        refreshTokenRepository.revokeAllBySessionId(session.getId(), now, reason);
    }

    @Transactional
    public void logoutAll(UUID userId) {
        Instant now = Instant.now();
        List<SessionEntity> sessions = sessionRepository.findByUserId(userId);

        for (SessionEntity session : sessions) {
            redisSessionStateService.revokeSession(session.getId(), session.getExpiresAt(), "user_logout_all");
        }

        sessionRepository.revokeAllByUserId(userId, now, "user_logout_all");
        refreshTokenRepository.revokeAllByUserId(userId, now, "user_logout_all");
    }
}
