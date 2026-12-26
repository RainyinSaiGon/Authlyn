package com.authlyn.modules.identity.mfa;

import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.util.OptionalLong;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

import static org.junit.jupiter.api.Assertions.assertEquals;

class TotpTest {

    /** The secret of the examples in RFC 6238, appendix B. */
    private static final byte[] SECRET = "12345678901234567890".getBytes(StandardCharsets.US_ASCII);

    @ParameterizedTest
    @CsvSource({"59, 287082", "1111111109, 081804", "1111111111, 050471", "1234567890, 005924",
            "2000000000, 279037", "20000000000, 353130"})
    void testMakesTheCodesOfTheStandard(long time, String code) {
        assertEquals(code, Totp.codeAt(SECRET, Totp.stepAt(Instant.ofEpochSecond(time))));
    }

    @Test
    void testAcceptsACodeOneStepOffButNotTwo() {
        Instant now = Instant.ofEpochSecond(1_234_567_890);
        long step = Totp.stepAt(now);

        for (long off = -1; off <= 1; off++) {
            assertEquals(OptionalLong.of(step + off), Totp.matchingStep(SECRET, Totp.codeAt(SECRET, step + off), now));
        }
        assertEquals(OptionalLong.empty(), Totp.matchingStep(SECRET, Totp.codeAt(SECRET, step - 2), now));
        assertEquals(OptionalLong.empty(), Totp.matchingStep(SECRET, Totp.codeAt(SECRET, step + 2), now));
    }

    /** The examples in RFC 4648, section 10, without padding. */
    @ParameterizedTest
    @CsvSource({"f, MY", "fo, MZXQ", "foo, MZXW6", "foob, MZXW6YQ", "fooba, MZXW6YTB", "foobar, MZXW6YTBOI"})
    void testWritesBase32(String text, String expected) {
        assertEquals(expected, Totp.base32(text.getBytes(StandardCharsets.US_ASCII)));
    }
}
