package com.authlyn.shared.security.state;

import java.time.Duration;
import java.time.Instant;

import org.junit.jupiter.api.Test;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.data.redis.core.ValueOperations;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.argThat;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoMoreInteractions;
import static org.mockito.Mockito.when;

class RedisSessionStateServiceTest {

    @Test
    void testEndsOnlyTheApplicationTokensIssuedBefore() {
        StringRedisTemplate redis = mock(StringRedisTemplate.class);
        @SuppressWarnings("unchecked")
        ValueOperations<String, String> values = mock(ValueOperations.class);
        when(redis.opsForValue()).thenReturn(values);
        doAnswer(call -> when(values.get(call.getArgument(0))).thenReturn(call.getArgument(1)))
                .when(values).set(anyString(), anyString(), eq(Duration.ofMinutes(16)));
        RedisSessionStateService service = new RedisSessionStateService(redis);
        Instant ended = Instant.parse("2026-12-26T07:00:00.900Z");

        assertFalse(service.isApplicationAccessEnded("ada", "acme", ended.minusSeconds(60)));
        service.endApplicationAccess("ada", "acme", ended, Duration.ofMinutes(16));

        assertTrue(service.isApplicationAccessEnded("ada", "acme", ended.minusSeconds(60)));
        assertTrue(service.isApplicationAccessEnded("ada", "acme", Instant.parse("2026-12-26T07:00:00Z")));
        assertFalse(service.isApplicationAccessEnded("ada", "acme", Instant.parse("2026-12-26T07:00:01Z")));
        assertFalse(service.isApplicationAccessEnded("ada", "other", ended.minusSeconds(60)));
        assertFalse(service.isApplicationAccessEnded("eve", "acme", ended.minusSeconds(60)));
    }

    @Test
    void testDeniesATokenUntilNoCheckAcceptsItAnymore() {
        StringRedisTemplate redis = mock(StringRedisTemplate.class);
        @SuppressWarnings("unchecked")
        ValueOperations<String, String> values = mock(ValueOperations.class);
        when(redis.opsForValue()).thenReturn(values);
        RedisSessionStateService service = new RedisSessionStateService(redis);

        service.denyToken("live", Instant.now().plusSeconds(600));
        service.denyToken("over", Instant.now().minusSeconds(61));

        verify(values).set(eq("authlyn:token:denied:live"), anyString(),
                argThat((Duration left) -> left.toSeconds() > 650 && left.toSeconds() <= 660));
        verifyNoMoreInteractions(values);
    }
}
