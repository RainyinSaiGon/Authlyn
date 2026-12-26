package com.authlyn.modules.identity.mfa;

import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;

import org.springframework.http.HttpStatus;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;
import org.springframework.web.util.UriUtils;

import com.authlyn.modules.identity.domain.RecoveryCodeEntity;
import com.authlyn.modules.identity.domain.TotpFactorEntity;
import com.authlyn.modules.identity.domain.UserEntity;
import com.authlyn.modules.identity.dto.MfaStatusResponse;
import com.authlyn.modules.identity.dto.TotpEnrollmentResponse;
import com.authlyn.modules.identity.repository.RecoveryCodeJpaRepository;
import com.authlyn.modules.identity.repository.TotpFactorJpaRepository;
import com.authlyn.modules.identity.repository.UserJpaRepository;
import com.authlyn.modules.platform.service.AuditLogService;
import com.authlyn.shared.mail.MailMessage;
import com.authlyn.shared.mail.MailService;
import com.authlyn.shared.security.TokenUtil;

/** Lets a signed-in user turn two-step sign-in on and off. */
@Service
public class MfaEnrollmentService {

    private static final String ISSUER = "Authlyn";
    private static final int RECOVERY_CODES = 8;
    private static final int RECOVERY_CODE_BYTES = 10;

    private final UserJpaRepository users;
    private final TotpFactorJpaRepository factors;
    private final RecoveryCodeJpaRepository recoveryCodes;
    private final SecondFactorService secondFactor;
    private final TotpSecretCipher cipher;
    private final PasswordEncoder passwordEncoder;
    private final AuditLogService auditLogService;
    private final MailService mailService;

    MfaEnrollmentService(UserJpaRepository users, TotpFactorJpaRepository factors,
                         RecoveryCodeJpaRepository recoveryCodes, SecondFactorService secondFactor,
                         TotpSecretCipher cipher, PasswordEncoder passwordEncoder,
                         AuditLogService auditLogService, MailService mailService) {
        this.users = users;
        this.factors = factors;
        this.recoveryCodes = recoveryCodes;
        this.secondFactor = secondFactor;
        this.cipher = cipher;
        this.passwordEncoder = passwordEncoder;
        this.auditLogService = auditLogService;
        this.mailService = mailService;
    }

    @Transactional(readOnly = true)
    public MfaStatusResponse status(UUID userId) {
        Instant enabledAt = factors.findByUserIdAndConfirmedAtIsNotNull(userId)
                .map(TotpFactorEntity::getConfirmedAt).orElse(null);
        return new MfaStatusResponse(cipher.isConfigured(), enabledAt != null, enabledAt,
                recoveryCodes.countByUserIdAndUsedAtIsNull(userId));
    }

    /** Makes a new secret for the user's app. Nothing changes at sign-in until {@link #confirm}. */
    @Transactional
    public TotpEnrollmentResponse enroll(UUID userId, String password) {
        secondFactor.limitAttempts(userId);
        UserEntity user = lock(userId);
        // Otherwise someone with a stolen session could lock the owner out with an app of their own.
        if (user.getPasswordHash() != null
                && (password == null || !passwordEncoder.matches(password, user.getPasswordHash()))) {
            throw new ResponseStatusException(HttpStatus.FORBIDDEN, "Password is wrong");
        }
        if (factors.existsByUserIdAndConfirmedAtIsNotNull(userId)) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "Two-step sign-in is already on");
        }
        byte[] secret = Totp.newSecret();
        factors.save(new TotpFactorEntity(userId, cipher.encrypt(secret)));
        String base32 = Totp.base32(secret);
        return new TotpEnrollmentResponse(base32, otpauthUri(user, base32));
    }

    /** Turns two-step sign-in on, once the app shows the right code. Returns the recovery codes, this one time. */
    @Transactional
    public List<String> confirm(UUID userId, String code) {
        secondFactor.limitAttempts(userId);
        UserEntity user = lock(userId);
        TotpFactorEntity factor = factors.findById(userId)
                .filter(pending -> pending.getConfirmedAt() == null)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.CONFLICT, "Nothing to confirm"));
        long step = Totp.matchingStep(cipher.decrypt(factor.getEncryptedSecret()), code.replaceAll("\\s", ""), Instant.now())
                .orElseThrow(SecondFactorService::wrongCode);
        factor.confirm(step);
        factors.saveAndFlush(factor);
        List<String> codes = replaceRecoveryCodes(userId);
        auditLogService.record(userId, userId, "mfa.totp_enrolled", Map.of());
        notify(user, "Two-step sign-in is on for your Authlyn account", "mfa-enabled");
        return codes;
    }

    @Transactional
    public void disable(UUID userId, String code) {
        UserEntity user = lockEnrolled(userId);
        secondFactor.require(user, code);
        recoveryCodes.deleteAllOf(userId);
        factors.deleteById(userId);
        auditLogService.record(userId, userId, "mfa.totp_removed", Map.of());
        notify(user, "Two-step sign-in is off for your Authlyn account", "mfa-disabled");
    }

    /**
     * Turns it off for a user who lost both the app and the recovery codes. Does nothing when it is already off.
     * An admin can't do this to their own account: that would let a stolen admin session skip the code.
     */
    @Transactional
    public void disableAsAdmin(UUID actingAdminId, UUID userId) {
        if (actingAdminId.equals(userId)) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "Use a code to turn it off for your own account");
        }
        UserEntity user = lock(userId);
        if (user.getDeletedAt() != null) {
            throw new ResponseStatusException(HttpStatus.NOT_FOUND, "User not found");
        }
        if (!factors.existsByUserIdAndConfirmedAtIsNotNull(userId)) {
            return;
        }
        recoveryCodes.deleteAllOf(userId);
        factors.deleteById(userId);
        auditLogService.record(actingAdminId, userId, "mfa.admin_removed", Map.of());
        notify(user, "Two-step sign-in is off for your Authlyn account", "mfa-removed-by-admin");
    }

    /** Replaces the recovery codes. The old ones stop working. */
    @Transactional
    public List<String> regenerateRecoveryCodes(UUID userId, String code) {
        UserEntity user = lockEnrolled(userId);
        secondFactor.require(user, code);
        List<String> codes = replaceRecoveryCodes(userId);
        auditLogService.record(userId, userId, "mfa.recovery_codes_replaced", Map.of());
        return codes;
    }

    /** Requests of one user that change these settings run one after the other. */
    private UserEntity lock(UUID userId) {
        return users.findByIdForUpdate(userId)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "User not found"));
    }

    private UserEntity lockEnrolled(UUID userId) {
        UserEntity user = lock(userId);
        if (!factors.existsByUserIdAndConfirmedAtIsNotNull(userId)) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "Two-step sign-in is off");
        }
        return user;
    }

    private List<String> replaceRecoveryCodes(UUID userId) {
        recoveryCodes.deleteAllOf(userId);
        List<String> codes = new ArrayList<>();
        for (int i = 0; i < RECOVERY_CODES; i++) {
            // 80 random bits, so an unsalted fast hash is enough.
            String code = Totp.base32(TokenUtil.randomBytes(RECOVERY_CODE_BYTES)).toLowerCase(Locale.ROOT);
            recoveryCodes.save(new RecoveryCodeEntity(userId, TokenUtil.sha256Hex(code)));
            codes.add(String.join("-", code.split("(?<=\\G.{4})")));
        }
        return codes;
    }

    private void notify(UserEntity user, String subject, String template) {
        if (!user.getEmail().isBlank()) {
            mailService.send(new MailMessage(user.getEmail(), subject, template, Map.of()));
        }
    }

    /** What the QR code says (the Key URI format of authenticator apps). */
    private static String otpauthUri(UserEntity user, String secret) {
        String account = user.getEmail().isBlank() ? "account" : user.getEmail();
        return "otpauth://totp/" + ISSUER + ":" + UriUtils.encode(account, StandardCharsets.UTF_8)
                + "?secret=" + secret + "&issuer=" + ISSUER + "&algorithm=SHA1&digits=6&period=30";
    }
}
