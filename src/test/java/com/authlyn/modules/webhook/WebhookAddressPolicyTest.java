package com.authlyn.modules.webhook;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class WebhookAddressPolicyTest {

    private final WebhookAddressPolicy policy = new WebhookAddressPolicy(false);

    @ParameterizedTest
    @ValueSource(strings = {"127.0.0.1", "localhost", "10.1.2.3", "172.20.0.1", "192.168.1.1", "169.254.169.254", "100.64.0.1",
            "0.0.0.0", "[::1]", "[::]", "[::ffff:127.0.0.1]", "[::ffff:10.0.0.1]", "[fd00::1]", "[fe80::1%1]",
            "[64:ff9b::a00:1]", "[2002:a00:1::]", "2130706433"})
    void testAddressesInsideTheNetworkAreRefused(String host) throws Exception {
        assertFalse(policy.mayConnectTo(host));
        assertTrue(new WebhookAddressPolicy(true).mayConnectTo(host));
    }

    @ParameterizedTest
    @ValueSource(strings = {"93.184.215.14", "172.32.0.1", "[2606:2800:21f:cb07:6820:80da:af6b:8b2c]"})
    void testPublicAddressesAreAllowed(String host) throws Exception {
        assertTrue(policy.mayConnectTo(host));
    }

    @ParameterizedTest
    @ValueSource(strings = {"http://example.com", "ftp://example.com", "https://", "https:///x", "example.com", "https://a b.com",
            "https://user:pw@example.com", "https://example.com/#x", "javascript:alert(1)"})
    void testOnlyPlainHttpsAddressesAreValid(String url) {
        assertFalse(policy.isValid(url));
    }

    @Test
    void testHttpIsValidOnlyWhenPrivateAddressesAreAllowed() {
        assertTrue(policy.isValid("https://example.com:8443/hooks?token=1"));
        assertTrue(new WebhookAddressPolicy(true).isValid("http://localhost:9000/hooks"));
    }
}
