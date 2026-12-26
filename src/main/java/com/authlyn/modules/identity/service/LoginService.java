package com.authlyn.modules.identity.service;

import java.time.Duration;
import java.time.Instant;
import java.util.Locale;
import java.util.UUID;

import org.springframework.http.HttpStatus;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

import com.authlyn.modules.identity.domain.RefreshTokenEntity;
import com.authlyn.modules.identity.domain.SessionEntity;
import com.authlyn.modules.identity.domain.SignInMethod;
import com.authlyn.modules.identity.domain.UserEntity;
import com.authlyn.modules.identity.dto.LoginRequest;
import com.authlyn.modules.identity.dto.LoginResponse;
import com.authlyn.modules.identity.dto.MfaChallengeRequest;
import com.authlyn.modules.identity.dto.SignInResponse;
import com.authlyn.modules.identity.mfa.MfaChallengeService;
import com.authlyn.modules.identity.repository.RefreshTokenJpaRepository;
import com.authlyn.modules.identity.repository.SessionJpaRepository;
import com.authlyn.modules.identity.repository.UserJpaRepository;
import com.authlyn.shared.security.TokenUtil;
import com.authlyn.shared.security.jwt.AuthlynJwtProperties;
import com.authlyn.shared.security.jwt.JwtTokenService;

@Service
public class LoginService {

    private final UserJpaRepository userRepository;
    private final SessionJpaRepository sessionRepository;
    private final RefreshTokenJpaRepository refreshTokenRepository;
    private final PasswordEncoder passwordEncoder;
    private final JwtTokenService jwtTokenService;
    private final AuthlynJwtProperties properties;
    private final MfaChallengeService mfaChallenges;
    private volatile String dummyPasswordHash;

    public LoginService(UserJpaRepository userRepository,
                        SessionJpaRepository sessionRepository,
                        RefreshTokenJpaRepository refreshTokenRepository,
                        PasswordEncoder passwordEncoder,
                        JwtTokenService jwtTokenService,
                        AuthlynJwtProperties properties,
                        MfaChallengeService mfaChallenges) {
        this.userRepository = userRepository;
        this.sessionRepository = sessionRepository;
        this.refreshTokenRepository = refreshTokenRepository;
        this.passwordEncoder = passwordEncoder;
        this.jwtTokenService = jwtTokenService;
        this.properties = properties;
        this.mfaChallenges = mfaChallenges;
    }

    /** A hash with the same cost as real ones, computed once, used when there is no real hash. */
    private String dummyPasswordHash() {
        String hash = dummyPasswordHash;
        if (hash == null) {
            hash = passwordEncoder.encode(TokenUtil.generateOpaqueToken());
            dummyPasswordHash = hash;
        }
        return hash;
    }

    /** The user these credentials belong to. Fails with 401 without saying whether the email exists. */
    public UserEntity authenticate(LoginRequest request) {
        String normalizedEmail = request.email().toLowerCase(Locale.ROOT).strip();

        UserEntity user = userRepository.findByEmail(normalizedEmail)
                .filter(u -> u.getDeletedAt() == null)
                .orElse(null);

        // Always run exactly one password hash check, so an unknown, deleted or social-only
        // account takes as long to reject as a wrong password. Returning before bcrypt would let
        // callers enumerate registered emails by response time.
        boolean hasPassword = user != null && user.getPasswordHash() != null;
        String hashToCheck = hasPassword ? user.getPasswordHash() : dummyPasswordHash();
        boolean passwordMatches = passwordEncoder.matches(request.password(), hashToCheck);

        if (!hasPassword || !passwordMatches) {
            throw new ResponseStatusException(HttpStatus.UNAUTHORIZED, "Invalid credentials");
        }
        return user;
    }

    /** Signs the user in, or asks for the second step when the user turned that on. */
    @Transactional
    public SignInResponse login(LoginRequest request, String userAgent) {
        UserEntity user = authenticate(request);
        return mfaChallenges.isRequiredFor(user.getId())
                ? mfaChallenges.start(user.getId(), SignInMethod.PASSWORD)
                : startSession(user, SignInMethod.PASSWORD, false, userAgent);
    }

    /** The second step of {@link #login}, or of a social login. */
    @Transactional
    public LoginResponse completeMfa(MfaChallengeRequest request, String userAgent) {
        MfaChallengeService.Passed passed = mfaChallenges.pass(request);
        return startSession(passed.user(), passed.firstStep(), true, userAgent);
    }

    private LoginResponse startSession(UserEntity user, SignInMethod signInMethod, boolean multiFactor, String userAgent) {
        Instant now = Instant.now();

        SessionEntity session = SessionEntity.start(user.getId(), userAgent, signInMethod,
                Duration.ofDays(properties.getRefreshTokenDays()));
        session.setMultiFactor(multiFactor);
        sessionRepository.save(session);

        String rawToken = TokenUtil.generateOpaqueToken();
        RefreshTokenEntity refreshToken = new RefreshTokenEntity();
        refreshToken.setId(UUID.randomUUID());
        refreshToken.setUserId(user.getId());
        refreshToken.setSessionId(session.getId());
        refreshToken.setTokenHash(TokenUtil.sha256Hex(rawToken));
        refreshToken.setIssuedAt(now);
        refreshToken.setExpiresAt(now.plus(Duration.ofDays(properties.getRefreshTokenDays())));
        refreshTokenRepository.save(refreshToken);

        String accessToken = jwtTokenService.issueAccessToken(
                user.getId(), session.getId(), user.getPlatformRole().accessTokenScopes());
        Instant expiresAt = session.getExpiresAt();

        return new LoginResponse(user.getId(), session.getId(), accessToken, rawToken, expiresAt);
    }
}
