package com.pulsecrm.customer;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import com.fasterxml.jackson.databind.ObjectMapper;
import java.time.Duration;
import java.util.HashMap;
import java.util.Map;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.data.redis.RedisConnectionFailureException;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.data.redis.core.ValueOperations;

class CustomerCacheTest {
    private StringRedisTemplate redis;
    private ValueOperations<String, String> values;
    private CustomerCache cache;
    private final Map<String, String> storedValues = new HashMap<>();

    @SuppressWarnings("unchecked")
    @BeforeEach
    void setUp() {
        redis = mock(StringRedisTemplate.class);
        values = mock(ValueOperations.class);
        when(redis.opsForValue()).thenReturn(values);
        when(values.get(anyString())).thenAnswer(call -> storedValues.get(call.getArgument(0)));
        doAnswer(call -> {
            storedValues.put(call.getArgument(0), call.getArgument(1));
            return null;
        }).when(values).set(anyString(), anyString(), any(Duration.class));
        when(redis.delete(anyString())).thenAnswer(call -> storedValues.remove(call.getArgument(0)) != null);
        cache = new CustomerCache(redis, new ObjectMapper(), 300);
    }

    @Test
    void profileIsCachedUntilInvalidatedThenReloadsUpdatedValue() {
        CustomerCache.ProfileData original = cache.getOrLoadProfile(
                7, () -> new CustomerCache.ProfileData("Initial", "111", "A"));
        CustomerCache.ProfileData cached = cache.getOrLoadProfile(
                7, () -> new CustomerCache.ProfileData("Wrong", "000", "X"));
        assertEquals(original, cached);

        cache.evictProfile(7);
        CustomerCache.ProfileData updated = cache.getOrLoadProfile(
                7, () -> new CustomerCache.ProfileData("Updated", "222", "B"));
        assertEquals("Updated", updated.name());
    }

    @Test
    void scoreIsReloadedAfterInvalidation() {
        cache.getOrLoadScore(8, () -> new CustomerCache.ScoreData(40, "LOW", "positive", 0.6, 0.8));
        cache.evictScore(8);

        CustomerCache.ScoreData updated = cache.getOrLoadScore(
                8, () -> new CustomerCache.ScoreData(91, "HIGH", "negative", -0.8, 0.9));
        assertEquals(91, updated.churnScore());
        assertEquals("negative", updated.sentimentLabel());
    }

    @Test
    void redisFailureFallsBackToLoader() {
        when(values.get(anyString())).thenThrow(new RedisConnectionFailureException("Redis unavailable"));
        doThrow(new RedisConnectionFailureException("Redis unavailable"))
                .when(values).set(anyString(), anyString(), any(Duration.class));

        CustomerCache.ProfileData profile = cache.getOrLoadProfile(
                9, () -> new CustomerCache.ProfileData("Database", "333", "C"));
        assertEquals("Database", profile.name());
    }
}
