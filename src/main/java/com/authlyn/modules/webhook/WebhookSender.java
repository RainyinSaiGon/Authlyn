package com.authlyn.modules.webhook;

import java.net.URI;
import java.net.UnknownHostException;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;

import org.springframework.security.oauth2.jose.jws.SignatureAlgorithm;
import org.springframework.security.oauth2.jwt.JwsHeader;
import org.springframework.security.oauth2.jwt.JwtClaimsSet;
import org.springframework.security.oauth2.jwt.JwtEncoder;
import org.springframework.security.oauth2.jwt.JwtEncoderParameters;
import org.springframework.stereotype.Component;

import com.authlyn.shared.security.jwt.AuthlynJwtProperties;

/**
 * Sends one event as a Security Event Token (RFC 8417) pushed over HTTP (RFC 8935). The token is a JWT signed with the
 * key behind {@code /.well-known/jwks.json}, so receivers need no shared secret. Its {@code typ} and {@code aud} keep it
 * from being taken for an access token.
 */
@Component
class WebhookSender {

    static final String TOKEN_TYPE = "secevent+jwt";
    static final String EVENT_URI = "urn:authlyn:event:";
    private static final Duration TIMEOUT = Duration.ofSeconds(10);

    private final HttpClient http = HttpClient.newBuilder()
            .version(HttpClient.Version.HTTP_1_1)
            .connectTimeout(TIMEOUT)
            // A redirect could lead to an address that was not checked.
            .followRedirects(HttpClient.Redirect.NEVER)
            .build();
    private final JwtEncoder jwtEncoder;
    private final AuthlynJwtProperties jwtProperties;
    private final WebhookAddressPolicy addressPolicy;

    WebhookSender(JwtEncoder jwtEncoder, AuthlynJwtProperties jwtProperties, WebhookAddressPolicy addressPolicy) {
        this.jwtEncoder = jwtEncoder;
        this.jwtProperties = jwtProperties;
        this.addressPolicy = addressPolicy;
    }

    /** Exactly one of the two is set: the status of the answer, or why there was none. */
    record Outcome(Integer responseStatus, String error) {
        boolean delivered() {
            return responseStatus != null && responseStatus >= 200 && responseStatus < 300;
        }
    }

    Outcome send(String url, WebhookDeliveryEntity delivery) throws InterruptedException {
        URI uri = URI.create(url);
        try {
            if (!addressPolicy.mayConnectTo(uri.getHost())) {
                return new Outcome(null, "address_not_allowed");
            }
        } catch (UnknownHostException e) {
            return new Outcome(null, "unknown_host");
        }
        HttpRequest request = HttpRequest.newBuilder(uri)
                .header("Content-Type", "application/" + TOKEN_TYPE)
                .header("Accept", "application/json")
                .header("User-Agent", "Authlyn-Webhooks")
                .POST(HttpRequest.BodyPublishers.ofString(token(url, delivery)))
                .build();
        CompletableFuture<HttpResponse<Void>> answer = http.sendAsync(request, HttpResponse.BodyHandlers.discarding());
        try {
            // Covers the whole answer, so a receiver can't keep the connection open with an endless one.
            return new Outcome(answer.get(TIMEOUT.toMillis(), TimeUnit.MILLISECONDS).statusCode(), null);
        } catch (TimeoutException e) {
            answer.cancel(true);
            return new Outcome(null, "timeout");
        } catch (ExecutionException e) {
            return new Outcome(null, "connection_failed");
        }
    }

    private String token(String url, WebhookDeliveryEntity delivery) {
        JwtClaimsSet claims = JwtClaimsSet.builder()
                .issuer(jwtProperties.getIssuer())
                .audience(List.of(url))
                .issuedAt(Instant.now())
                .id(delivery.getId().toString())
                .claim("toe", delivery.getCreatedAt().getEpochSecond())
                .claim("events", Map.of(EVENT_URI + delivery.getEventType(), delivery.getPayload()))
                .build();
        return jwtEncoder.encode(JwtEncoderParameters.from(
                JwsHeader.with(SignatureAlgorithm.RS256).type(TOKEN_TYPE).build(), claims)).getTokenValue();
    }
}
