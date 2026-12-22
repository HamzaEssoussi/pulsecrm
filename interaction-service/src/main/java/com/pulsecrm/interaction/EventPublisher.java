package com.pulsecrm.interaction;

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

    public void publish(String key, String type, Long entityId, Map<String, Object> payload) {
        UUID eventId = UUID.nameUUIDFromBytes((type + ":" + entityId).getBytes(StandardCharsets.UTF_8));
        DomainEvent event = new DomainEvent(eventId, type, Instant.now(), payload);
        try {
            kafka.send("interaction-events", key, mapper.writeValueAsString(event)).get(10, TimeUnit.SECONDS);
        } catch (InterruptedException error) {
            Thread.currentThread().interrupt();
            throw new IllegalStateException("Interrupted while publishing " + type, error);
        } catch (Exception error) {
            throw new IllegalStateException("Could not publish " + type + " to interaction-events", error);
        }
    }
}
