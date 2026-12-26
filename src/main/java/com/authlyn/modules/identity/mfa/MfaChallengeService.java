package com.authlyn.modules.identity.mfa;

import java.time.Duration;
import java.time.Instant;
import java.util.UUID;

import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

import com.authlyn.modules.identity.domain.SignInMethod;
import com.authlyn.modules.identity.domain.UserEntity;
import com.authlyn.modules.identity.dto.MfaChallengeRequest;
import com.authlyn.modules.identity.dto.MfaChallengeResponse;
import com.authlyn.modules.identity.repository.TotpFactorJpaRepository;
import com.authlyn.modules.identity.repository.UserJpaRepository;
import com.authlyn.shared.security.TokenUtil;

/**
 * The second step of a sign-in. The first step ends in a short-lived token instead of a session, and the session
 * starts when that token comes back with a code.
 */
@Service
public class MfaChallengeService {

    static final Duration LIFETIME = Duration.ofMinutes(5);
    private static final String KEY_PREFIX = "authlyn:mfa:challenge:";

    private final StringRedisTemplate redisTemplate;
    private final TotpFactorJpaRepository factors;
    private final UserJpaRepository users;
    private final SecondFactorService secondFactor;

    MfaChallengeService(StringRedisTemplate redisTemplate, TotpFactorJpaRepository factors, UserJpaRepository users,
                        SecondFactorService secondFactor) {
        this.redisTemplate = redisTemplate;
        this.factors = factors;
        this.users = users;
        this.secondFactor = secondFactor;
    }

    /** A user who proved who they are, twice. */
    public record Passed(UserEntity user, SignInMethod firstStep) {}

    @Transactional(readOnly = true)
    public boolean isRequiredFor(UUID userId) {
        return factors.existsByUserIdAndConfirmedAtIsNotNull(userId);
    }

    /** Call this only after the user passed the first step. */
    public MfaChallengeResponse start(UUID userId, SignInMethod firstStep) {
        String token = TokenUtil.generateOpaqueToken();
        redisTemplate.opsForValue().set(key(token), userId + ":" + firstStep.name(), LIFETIME);
        return new MfaChallengeResponse(token, Instant.now().plus(LIFETIME));
    }

    /**
     * Fails with 401 when the sign-in has to start again, and with 403 when only the code is wrong.
     * Runs in the caller's transaction, so a code is used up only if the session starts.
     */
    @Transactional(propagation = Propagation.MANDATORY)
    public Passed pass(MfaChallengeRequest request) {
        String key = key(request.mfaToken());
        String challenge = redisTemplate.opsForValue().get(key);
        if (challenge == null) {
            throw startAgain();
        }
        String[] parts = challenge.split(":", 2);
        UserEntity user = users.findById(UUID.fromString(parts[0]))
                .filter(u -> u.getDeletedAt() == null)
                .filter(u -> isRequiredFor(u.getId()))
                .orElseThrow(MfaChallengeService::startAgain);
        secondFactor.require(user, request.code());
        // Only one of two requests at the same moment gets it.
        if (redisTemplate.opsForValue().getAndDelete(key) == null) {
            throw startAgain();
        }
        return new Passed(user, SignInMethod.valueOf(parts[1]));
    }

    private static String key(String token) {
        return KEY_PREFIX + TokenUtil.sha256Hex(token);
    }

    private static ResponseStatusException startAgain() {
        return new ResponseStatusException(HttpStatus.UNAUTHORIZED, "Sign in again");
    }
}
