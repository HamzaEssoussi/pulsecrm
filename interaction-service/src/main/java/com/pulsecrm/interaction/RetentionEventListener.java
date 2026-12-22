package com.pulsecrm.interaction;

import com.fasterxml.jackson.databind.ObjectMapper;
import org.springframework.kafka.annotation.KafkaListener;
import org.springframework.kafka.support.Acknowledgment;
import org.springframework.stereotype.Component;

import java.time.Instant;
import java.util.Map;

@Component
public class RetentionEventListener {
    private final ObjectMapper mapper;
    private final RetentionTaskProjectionRepository tasks;

    public RetentionEventListener(ObjectMapper mapper, RetentionTaskProjectionRepository tasks) {
        this.mapper = mapper;
        this.tasks = tasks;
    }

    @KafkaListener(topics = "retention-events", groupId = "interaction-service")
    public void onRetentionEvent(String rawEvent, Acknowledgment acknowledgment) throws Exception {
        DomainEvent event = mapper.readValue(rawEvent, DomainEvent.class);
        if ("TASK_CREATED".equals(event.type()) || "TASK_STATUS_UPDATED".equals(event.type())) {
            Map<String, Object> payload = event.payload();
            Long taskId = number(payload, "taskId").longValue();
            Instant occurredAt = event.timestamp();
            Instant createdAt = instant(payload.get("createdAt"), occurredAt);
            Instant updatedAt = instant(payload.get("updatedAt"), occurredAt);
            Object completed = payload.get("completedAt");
            RetentionTaskProjection projection = tasks.findById(taskId).orElseGet(
                    () -> new RetentionTaskProjection(taskId, null, null, null, 0, null,
                            null, null, null, createdAt, updatedAt, null));
            projection.update(
                    number(payload, "customerId").longValue(),
                    string(payload.get("customerName")),
                    string(payload.get("agentName")),
                    number(payload, "score").intValue(),
                    payload.get("scoreAfter") instanceof Number scoreAfter ? scoreAfter.intValue() : null,
                    string(payload.get("message")),
                    string(payload.get("strategy")),
                    string(payload.get("status")),
                    createdAt,
                    updatedAt,
                    completed == null ? null : instant(completed, null));
            tasks.saveAndFlush(projection);
        }
        acknowledgment.acknowledge();
    }

    private static Number number(Map<String, Object> payload, String field) {
        Object value = payload.get(field);
        if (value instanceof Number number) {
            return number;
        }
        throw new IllegalArgumentException("Retention event is missing numeric field: " + field);
    }

    private static String string(Object value) {
        return value == null ? null : String.valueOf(value);
    }

    private static Instant instant(Object value, Instant fallback) {
        if (value instanceof Instant instant) {
            return instant;
        }
        if (value != null) {
            return Instant.parse(String.valueOf(value));
        }
        if (fallback != null) {
            return fallback;
        }
        return null;
    }
}
