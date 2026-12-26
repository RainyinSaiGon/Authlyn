package com.authlyn.modules.identity.service;

import java.time.Duration;
import java.time.Instant;
import java.util.Map;
import java.util.UUID;

import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

import com.authlyn.modules.identity.domain.RefreshTokenEntity;
import com.authlyn.modules.identity.domain.SessionEntity;
import com.authlyn.modules.identity.domain.UserEntity;
import com.authlyn.modules.identity.dto.RefreshRequest;
import com.authlyn.modules.identity.dto.RefreshResponse;
import com.authlyn.modules.identity.repository.RefreshTokenJpaRepository;
import com.authlyn.modules.identity.repository.SessionJpaRepository;
import com.authlyn.modules.identity.repository.UserJpaRepository;
import com.authlyn.modules.platform.service.AuditLogService;
import com.authlyn.shared.security.TokenUtil;
import com.authlyn.shared.security.jwt.AuthlynJwtProperties;
import com.authlyn.shared.security.jwt.JwtTokenService;
import com.authlyn.shared.security.state.RedisSessionStateService;

import io.micrometer.core.instrument.Counter;
import io.micrometer.core.instrument.MeterRegistry;
import io.micrometer.core.instrument.Timer;

@Service
public class RefreshService {

    private final RefreshTokenJpaRepository refreshTokenRepository;
    private final SessionJpaRepository sessionRepository;
    private final UserJpaRepository userRepository;
    private final JwtTokenService jwtTokenService;
    private final AuthlynJwtProperties properties;
    private final RedisSessionStateService redisSessionStateService;
    private final AuditLogService auditLogService;
    private final Timer rotateTimer;
    private final Counter reuseDetectedCounter;

    public RefreshService(RefreshTokenJpaRepository refreshTokenRepository,
                          SessionJpaRepository sessionRepository,
                          UserJpaRepository userRepository,
                          JwtTokenService jwtTokenService,
                          AuthlynJwtProperties properties,
                          RedisSessionStateService redisSessionStateService,
                          AuditLogService auditLogService,
                          MeterRegistry meterRegistry) {
        this.refreshTokenRepository = refreshTokenRepository;
        this.sessionRepository = sessionRepository;
        this.userRepository = userRepository;
        this.jwtTokenService = jwtTokenService;
        this.properties = properties;
        this.redisSessionStateService = redisSessionStateService;
        this.auditLogService = auditLogService;
        this.rotateTimer = Timer.builder("authlyn.refresh.rotate.duration")
                .description("Time to complete a refresh token rotation")
                .register(meterRegistry);
        this.reuseDetectedCounter = Counter.builder("authlyn.refresh.reuse_detected.total")
                .description("Number of refresh token reuse-detection events")
                .register(meterRegistry);
    }

    // The 401 thrown on reuse must not undo the revocations written just before it.
    @Transactional(noRollbackFor = ResponseStatusException.class)
    public RefreshResponse rotate(RefreshRequest request) {
        Timer.Sample sample = Timer.start();
        try {
            return doRotate(request);
        } finally {
            sample.stop(rotateTimer);
        }
    }

    private RefreshResponse doRotate(RefreshRequest request) {
        String tokenHash = TokenUtil.sha256Hex(request.refreshToken());

        // PESSIMISTIC_WRITE lock on findByTokenHash serializes concurrent rotations
        // of the same token. Without this, two threads can both read replacedByTokenId==null
        // and both proceed to issue a new token (silent duplicate rotation).
        RefreshTokenEntity token = refreshTokenRepository.findByTokenHash(tokenHash)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.UNAUTHORIZED, "Invalid refresh token"));

        Instant now = Instant.now();

        // Reuse detection: token was already rotated — this is a stolen-token signal.
        // Revoke the entire session family to contain the breach.
        if (token.getReplacedByTokenId() != null) {
            if (!token.isReuseDetected()) {
                auditLogService.record(null, token.getUserId(), "session.refresh_reuse_detected",
                        Map.of("sessionId", token.getSessionId().toString()));
            }
            token.setReuseDetected(true);
            refreshTokenRepository.save(token);
            redisSessionStateService.revokeSession(token.getSessionId(), token.getExpiresAt(), "reuse_detected");
            refreshTokenRepository.revokeAllBySessionId(token.getSessionId(), now, "reuse_detected");
            sessionRepository.revoke(token.getSessionId(), now, "reuse_detected");
            reuseDetectedCounter.increment();
            throw new ResponseStatusException(HttpStatus.UNAUTHORIZED, "Refresh token reuse detected");
        }

        if (token.getRevokedAt() != null) {
            throw new ResponseStatusException(HttpStatus.UNAUTHORIZED, "Refresh token revoked");
        }

        // 5-second grace window absorbs client-side clock skew and retry races.
        if (token.getExpiresAt().plusSeconds(5).isBefore(now)) {
            throw new ResponseStatusException(HttpStatus.UNAUTHORIZED, "Refresh token expired");
        }

        SessionEntity session = sessionRepository.findById(token.getSessionId())
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.UNAUTHORIZED, "Session not found"));

        if (session.getRevokedAt() != null) {
            throw new ResponseStatusException(HttpStatus.UNAUTHORIZED, "Session revoked");
        }

        UserEntity user = userRepository.findById(token.getUserId())
                .filter(u -> u.getDeletedAt() == null)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.UNAUTHORIZED, "User not found"));

        // Issue successor token atomically with marking the old one consumed.
        String newRawToken = TokenUtil.generateOpaqueToken();
        RefreshTokenEntity newToken = new RefreshTokenEntity();
        newToken.setId(UUID.randomUUID());
        newToken.setUserId(token.getUserId());
        newToken.setSessionId(token.getSessionId());
        newToken.setTokenHash(TokenUtil.sha256Hex(newRawToken));
        newToken.setIssuedAt(now);
        newToken.setExpiresAt(now.plus(Duration.ofDays(properties.getRefreshTokenDays())));
        refreshTokenRepository.save(newToken);

        token.setReplacedByTokenId(newToken.getId());
        refreshTokenRepository.save(token);

        session.setLastSeenAt(now);
        sessionRepository.save(session);

        String accessToken = jwtTokenService.issueAccessToken(
                token.getUserId(), token.getSessionId(), user.getPlatformRole().accessTokenScopes());
        Instant accessTokenExpiresAt = now.plus(Duration.ofMinutes(properties.getAccessTokenMinutes()));

        return new RefreshResponse(accessToken, newRawToken, accessTokenExpiresAt);
    }
}
