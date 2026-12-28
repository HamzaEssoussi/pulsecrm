package com.pulsecrm.customer;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.time.Duration;
import java.util.Optional;
import java.util.function.Supplier;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.dao.DataAccessException;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.stereotype.Component;

@Component
public class CustomerCache {
    public record ProfileData(String name, String phone, String address) {}
    public record ScoreData(
            Integer churnScore,
            String riskLevel,
            String sentimentLabel,
            Double sentimentScore,
            Double sentimentConfidence) {}

    private static final Logger logger = LoggerFactory.getLogger(CustomerCache.class);

    private final StringRedisTemplate redis;
    private final ObjectMapper mapper;
    private final Duration ttl;

    public CustomerCache(
            StringRedisTemplate redis,
            ObjectMapper mapper,
            @Value("${CACHE_TTL_SECONDS:300}") long ttlSeconds) {
        if (ttlSeconds < 1) {
            throw new IllegalArgumentException("CACHE_TTL_SECONDS must be at least 1");
        }
        this.redis = redis;
        this.mapper = mapper;
        this.ttl = Duration.ofSeconds(ttlSeconds);
    }

    public ProfileData getOrLoadProfile(long customerId, Supplier<ProfileData> loader) {
        return get("profile:" + customerId, customerId, ProfileData.class)
                .orElseGet(() -> store("profile:" + customerId, customerId, loader.get()));
    }

    public ScoreData getOrLoadScore(long customerId, Supplier<ScoreData> loader) {
        return get("score:" + customerId, customerId, ScoreData.class)
                .orElseGet(() -> store("score:" + customerId, customerId, loader.get()));
    }

    public void evictProfile(long customerId) {
        evict("profile:" + customerId, customerId);
    }

    public void evictScore(long customerId) {
        evict("score:" + customerId, customerId);
    }

    public static ProfileData profileOf(Customer customer) {
        return new ProfileData(customer.getName(), customer.getPhone(), customer.getAddress());
    }

    public static ScoreData scoreOf(Customer customer) {
        return new ScoreData(customer.getChurnScore(), customer.getRiskLevel(), customer.getSentimentLabel(),
                customer.getSentimentScore(), customer.getSentimentConfidence());
    }

    private <T> Optional<T> get(String key, long customerId, Class<T> type) {
        final String json;
        try {
            json = redis.opsForValue().get(key);
        } catch (DataAccessException error) {
            logger.warn("Redis cache read unavailable for customer {}", customerId, error);
            logMiss(customerId);
            return Optional.empty();
        }
        if (json == null) {
            logMiss(customerId);
            return Optional.empty();
        }
        try {
            T value = mapper.readValue(json, type);
            logger.info("cache HIT customer={}", customerId);
            return Optional.of(value);
        } catch (JsonProcessingException error) {
            logger.warn("Invalid Redis cache value for customer {}", customerId, error);
            evict(key, customerId);
            logMiss(customerId);
            return Optional.empty();
        }
    }

    private <T> T store(String key, long customerId, T value) {
        try {
            redis.opsForValue().set(key, mapper.writeValueAsString(value), ttl);
        } catch (JsonProcessingException error) {
            logger.error("Could not serialize cache value for customer {}", customerId, error);
        } catch (DataAccessException error) {
            logger.warn("Redis cache write unavailable for customer {}", customerId, error);
        }
        return value;
    }

    private void evict(String key, long customerId) {
        try {
            redis.delete(key);
        } catch (DataAccessException error) {
            logger.warn("Redis cache eviction unavailable for customer {}", customerId, error);
        }
    }

    private void logMiss(long customerId) {
        logger.info("cache MISS customer={}", customerId);
    }
}
