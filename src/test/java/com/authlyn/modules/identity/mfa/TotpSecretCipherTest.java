package com.authlyn.modules.identity.mfa;

import java.util.Base64;

import org.junit.jupiter.api.Test;
import org.springframework.web.server.ResponseStatusException;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

class TotpSecretCipherTest {

    private static final String KEY = Base64.getEncoder().encodeToString(new byte[32]);

    @Test
    void testDecryptsWhatItEncryptedAndNeverRepeatsItself() {
        TotpSecretCipher cipher = new TotpSecretCipher(KEY);
        byte[] secret = Totp.newSecret();

        String encrypted = cipher.encrypt(secret);

        assertArrayEquals(secret, cipher.decrypt(encrypted));
        assertNotEquals(encrypted, cipher.encrypt(secret));
    }

    @Test
    void testRefusesAChangedSecretAndABadKey() {
        TotpSecretCipher cipher = new TotpSecretCipher(KEY);
        byte[] changed = Base64.getDecoder().decode(cipher.encrypt(Totp.newSecret()));
        changed[changed.length - 1] ^= 1;

        assertThrows(IllegalStateException.class, () -> cipher.decrypt(Base64.getEncoder().encodeToString(changed)));
        assertThrows(IllegalStateException.class, () -> new TotpSecretCipher("too-short"));
    }

    @Test
    void testIsUnavailableWithoutAKey() {
        TotpSecretCipher cipher = new TotpSecretCipher("");

        assertFalse(cipher.isConfigured());
        assertThrows(ResponseStatusException.class, () -> cipher.encrypt(Totp.newSecret()));
    }
}
