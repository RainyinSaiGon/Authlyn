package com.authlyn.shared.config;

import java.io.IOException;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;

import org.junit.jupiter.api.Test;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.test.context.bean.override.mockito.MockitoBean;

import com.authlyn.shared.mail.MailService;
import com.authlyn.shared.ratelimit.LoginAttemptLimiter;
import com.authlyn.shared.security.state.RedisSessionStateService;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;

/** Uses a real port, because MockMvc never makes the second trip to the error page that a server makes. */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT, properties = {
        "spring.datasource.url=jdbc:h2:mem:authlyn-errors-it;MODE=PostgreSQL;DB_CLOSE_DELAY=-1",
        "spring.datasource.username=sa",
        "spring.datasource.password=",
        "spring.jpa.hibernate.ddl-auto=create-drop",
        "spring.flyway.enabled=false",
        "authlyn.jwt.allow-ephemeral-key=true"
})
class PublicErrorStatusIntegrationTest {

    @LocalServerPort private int port;
    @MockitoBean private RedisSessionStateService redisSessionStateService;
    @MockitoBean private StringRedisTemplate redisTemplate;
    @MockitoBean private MailService mailService;
    @MockitoBean private LoginAttemptLimiter attemptLimiter;

    @Test
    void testInvalidSignupReturnsBadRequestWithoutDetails() throws Exception {
        HttpResponse<String> response = signUp("{\"email\":\"not-an-email\"}");

        assertEquals(400, response.statusCode());
        assertFalse(response.body().contains("not-an-email"));
        assertFalse(response.body().contains("trace"));
    }

    @Test
    void testSecondSignupWithTheSameEmailReturnsConflict() throws Exception {
        String body = "{\"email\":\"maya@example.com\",\"password\":\"SecurePass1!\"}";

        assertEquals(201, signUp(body).statusCode());
        assertEquals(409, signUp(body).statusCode());
    }

    @Test
    void testErrorPageAndProtectedPathsStillNeedAToken() throws Exception {
        assertEquals(401, send(HttpRequest.newBuilder(uri("/error"))).statusCode());
        assertEquals(401, send(HttpRequest.newBuilder(uri("/api/me"))).statusCode());
        assertEquals(401, send(HttpRequest.newBuilder(uri("/api/admin/users"))).statusCode());
    }

    private HttpResponse<String> signUp(String body) throws IOException, InterruptedException {
        return send(HttpRequest.newBuilder(uri("/api/public/auth/signup"))
                .header("Content-Type", "application/json")
                .POST(HttpRequest.BodyPublishers.ofString(body)));
    }

    private static HttpResponse<String> send(HttpRequest.Builder request) throws IOException, InterruptedException {
        try (HttpClient client = HttpClient.newHttpClient()) {
            return client.send(request.build(), HttpResponse.BodyHandlers.ofString());
        }
    }

    private URI uri(String path) {
        return URI.create("http://localhost:" + port + path);
    }
}
