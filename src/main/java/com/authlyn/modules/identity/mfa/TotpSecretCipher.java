package com.authlyn.modules.identity.mfa;

import java.util.Base64;

import javax.crypto.spec.SecretKeySpec;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpStatus;
import org.springframework.security.crypto.encrypt.AesBytesEncryptor;
import org.springframework.security.crypto.encrypt.AesBytesEncryptor.CipherAlgorithm;
import org.springframework.security.crypto.encrypt.BytesEncryptor;
import org.springframework.security.crypto.keygen.KeyGenerators;
import org.springframework.stereotype.Component;
import org.springframework.util.StringUtils;
import org.springframework.web.server.ResponseStatusException;

/**
 * Encrypts the secrets of authenticator apps, so that a copy of the database is not enough to make codes.
 * Two-step sign-in can't be turned on while no key is configured.
 */
@Component
class TotpSecretCipher {

    private static final int KEY_BYTES = 32;
    private static final int GCM_NONCE_BYTES = 12;

    private final BytesEncryptor encryptor;

    TotpSecretCipher(@Value("${authlyn.security.mfa-encryption-key:}") String key) {
        this.encryptor = StringUtils.hasText(key) ? encryptor(key.strip()) : null;
    }

    private static BytesEncryptor encryptor(String key) {
        byte[] bytes;
        try {
            bytes = Base64.getDecoder().decode(key);
        } catch (IllegalArgumentException e) {
            bytes = new byte[0];
        }
        if (bytes.length != KEY_BYTES) {
            throw new IllegalStateException("AUTHLYN_MFA_ENCRYPTION_KEY must be 32 random bytes in base64");
        }
        return new AesBytesEncryptor(new SecretKeySpec(bytes, "AES"), KeyGenerators.secureRandom(GCM_NONCE_BYTES),
                CipherAlgorithm.GCM);
    }

    boolean isConfigured() {
        return encryptor != null;
    }

    String encrypt(byte[] secret) {
        return Base64.getEncoder().encodeToString(required().encrypt(secret));
    }

    byte[] decrypt(String encrypted) {
        return required().decrypt(Base64.getDecoder().decode(encrypted));
    }

    private BytesEncryptor required() {
        if (encryptor == null) {
            throw new ResponseStatusException(HttpStatus.SERVICE_UNAVAILABLE, "Two-step sign-in is not configured");
        }
        return encryptor;
    }
}
