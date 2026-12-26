package com.authlyn.modules.identity.mfa;

import java.time.Instant;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;

import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

import com.authlyn.modules.identity.domain.UserEntity;
import com.authlyn.modules.identity.repository.RecoveryCodeJpaRepository;
import com.authlyn.modules.identity.repository.TotpFactorJpaRepository;
import com.authlyn.modules.platform.service.AuditLogService;
import com.authlyn.shared.mail.MailMessage;
import com.authlyn.shared.mail.MailService;
import com.authlyn.shared.ratelimit.LoginAttemptLimiter;
import com.authlyn.shared.security.TokenUtil;

/** Checks the codes of users who turned on two-step sign-in. Every code works once. */
@Service
class SecondFactorService {

    private final TotpFactorJpaRepository factors;
    private final RecoveryCodeJpaRepository recoveryCodes;
    private final TotpSecretCipher cipher;
    private final LoginAttemptLimiter attemptLimiter;
    private final AuditLogService auditLogService;
    private final MailService mailService;

    SecondFactorService(TotpFactorJpaRepository factors, RecoveryCodeJpaRepository recoveryCodes,
                        TotpSecretCipher cipher, LoginAttemptLimiter attemptLimiter,
                        AuditLogService auditLogService, MailService mailService) {
        this.factors = factors;
        this.recoveryCodes = recoveryCodes;
        this.cipher = cipher;
        this.attemptLimiter = attemptLimiter;
        this.auditLogService = auditLogService;
        this.mailService = mailService;
    }

    /** Uses up a code from the app or a recovery code. Fails with 403 when it is wrong or was used before. */
    @Transactional(propagation = Propagation.MANDATORY)
    void require(UserEntity user, String code) {
        limitAttempts(user.getId());
        String typed = code.replaceAll("[\\s-]", "").toLowerCase(Locale.ROOT);
        boolean accepted = typed.matches("\\d{6}") ? useAppCode(user.getId(), typed) : useRecoveryCode(user, typed);
        if (!accepted) {
            throw wrongCode();
        }
    }

    /** Six digits are quick to guess, so the limit is per user: a new sign-in doesn't start it again. */
    void limitAttempts(UUID userId) {
        if (attemptLimiter.isBlocked("mfa:" + userId)) {
            throw new ResponseStatusException(HttpStatus.TOO_MANY_REQUESTS, "Too many attempts");
        }
    }

    /** Not 401: for a signed-in user that means the access token is bad. */
    static ResponseStatusException wrongCode() {
        return new ResponseStatusException(HttpStatus.FORBIDDEN, "Wrong code");
    }

    private boolean useAppCode(UUID userId, String code) {
        return factors.findByUserIdAndConfirmedAtIsNotNull(userId)
                .map(factor -> Totp.matchingStep(cipher.decrypt(factor.getEncryptedSecret()), code, Instant.now()))
                .filter(step -> step.isPresent() && factors.markStepUsed(userId, step.getAsLong()) == 1)
                .isPresent();
    }

    private boolean useRecoveryCode(UserEntity user, String code) {
        if (recoveryCodes.markUsed(user.getId(), TokenUtil.sha256Hex(code), Instant.now()) == 0) {
            return false;
        }
        String left = String.valueOf(recoveryCodes.countByUserIdAndUsedAtIsNull(user.getId()));
        auditLogService.record(user.getId(), user.getId(), "mfa.recovery_code_used", Map.of("left", left));
        if (!user.getEmail().isBlank()) {
            mailService.send(new MailMessage(user.getEmail(), "A recovery code was used for your Authlyn account",
                    "recovery-code-used", Map.of("left", left)));
        }
        return true;
    }
}
