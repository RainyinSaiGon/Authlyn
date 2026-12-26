package com.authlyn.modules.webhook;

import java.net.InetAddress;
import java.net.URI;
import java.net.UnknownHostException;
import java.util.List;
import java.util.stream.Stream;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.security.web.util.matcher.IpAddressMatcher;
import org.springframework.stereotype.Component;

/**
 * Where events may go. Authlyn makes these requests from inside its own network, so without this check an admin could
 * use a webhook to reach services that only that network should reach.
 */
@Component
class WebhookAddressPolicy {

    /** Addresses that are not on the public internet, or that lead to one that is not. */
    private static final List<IpAddressMatcher> NOT_PUBLIC = Stream.of(
            "0.0.0.0/8", "10.0.0.0/8", "100.64.0.0/10", "127.0.0.0/8", "169.254.0.0/16", "172.16.0.0/12", "192.0.0.0/24",
            "192.168.0.0/16", "198.18.0.0/15", "224.0.0.0/4", "240.0.0.0/4",
            "::/96", "64:ff9b::/96", "64:ff9b:1::/48", "2001::/32", "2002::/16", "fc00::/7", "fe80::/10", "fec0::/10",
            "ff00::/8").map(IpAddressMatcher::new).toList();

    private final boolean allowPrivate;

    WebhookAddressPolicy(@Value("${authlyn.webhooks.allow-private-addresses:false}") boolean allowPrivate) {
        this.allowPrivate = allowPrivate;
    }

    boolean isValid(String url) {
        try {
            URI uri = URI.create(url);
            boolean scheme = "https".equalsIgnoreCase(uri.getScheme())
                    || allowPrivate && "http".equalsIgnoreCase(uri.getScheme());
            return scheme && uri.getHost() != null && uri.getUserInfo() == null && uri.getFragment() == null;
        } catch (IllegalArgumentException notAnAddress) {
            return false;
        }
    }

    /**
     * Checked before every attempt, because a name can point somewhere else later. The HTTP client looks the name up
     * again, but gets the same answer from Java's DNS cache, which keeps it for 30 seconds by default.
     */
    boolean mayConnectTo(String host) throws UnknownHostException {
        if (allowPrivate) {
            return true;
        }
        for (InetAddress address : InetAddress.getAllByName(host)) {
            String ip = address.getHostAddress().replaceFirst("%.*", "");
            if (NOT_PUBLIC.stream().anyMatch(range -> range.matches(ip))) {
                return false;
            }
        }
        return true;
    }
}
