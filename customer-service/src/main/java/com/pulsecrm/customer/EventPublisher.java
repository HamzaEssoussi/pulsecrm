package com.pulsecrm.customer;

import com.fasterxml.jackson.databind.ObjectMapper;
import org.springframework.kafka.core.KafkaTemplate;
import org.springframework.stereotype.Component;

import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.TimeUnit;

@Component
public class EventPublisher {
    private final KafkaTemplate<String, String> kafka;
    private final ObjectMapper mapper;

    public EventPublisher(KafkaTemplate<String, String> kafka, ObjectMapper mapper) {
        this.kafka = kafka;
        this.mapper = mapper;
    }

    public void publish(String topic, String key, String type, Map<String, Object> payload) {
        publish(topic, key, UUID.randomUUID(), type, payload);
    }

    public void publish(String topic, String key, UUID eventId, String type, Map<String, Object> payload) {
        DomainEvent event = new DomainEvent(eventId, type, Instant.now(), payload);
        try {
            kafka.send(topic, key, mapper.writeValueAsString(event)).get(10, TimeUnit.SECONDS);
        } catch (InterruptedException error) {
            Thread.currentThread().interrupt();
            throw new IllegalStateException("Interrupted while publishing " + type, error);
        } catch (Exception error) {
            throw new IllegalStateException("Could not publish " + type + " to " + topic, error);
        }
    }

    public static UUID derivedEventId(UUID sourceEventId, String type) {
        return UUID.nameUUIDFromBytes((sourceEventId + ":" + type).getBytes(StandardCharsets.UTF_8));
    }
}
