package com.pulsecrm.interaction;

import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.mock.mockito.MockBean;
import org.springframework.kafka.support.Acknowledgment;

import java.time.Instant;
import java.util.Map;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.mockito.Mockito.mock;

@SpringBootTest
class RetentionEventListenerTest {
    @Autowired ObjectMapper mapper;
    @Autowired RetentionEventListener listener;
    @Autowired RetentionTaskProjectionRepository tasks;
    @MockBean EventPublisher events;

    @Test
    void retentionEventsUpdateTimelineProjectionIdempotently() throws Exception {
        long taskId = System.currentTimeMillis();
        Instant createdAt = Instant.parse("2026-01-02T10:00:00Z");
        Map<String, Object> createdPayload = Map.of(
                "taskId", taskId,
                "customerId", 42L,
                "customerName", "Client",
                "agentName", "Agent",
                "score", 91,
                "message", "Contacter le client",
                "strategy", "SUPPORT_CALL",
                "status", "OPEN",
                "createdAt", createdAt,
                "updatedAt", createdAt);
        String createdEvent = mapper.writeValueAsString(
                new DomainEvent(UUID.randomUUID(), "TASK_CREATED", createdAt, createdPayload));
        Acknowledgment acknowledgment = mock(Acknowledgment.class);

        listener.onRetentionEvent(createdEvent, acknowledgment);
        listener.onRetentionEvent(createdEvent, acknowledgment);

        RetentionTaskProjection projection = tasks.findById(taskId).orElseThrow();
        assertEquals(42L, projection.getCustomerId());
        assertEquals("OPEN", projection.getStatus());

        Instant completedAt = createdAt.plusSeconds(3600);
        Map<String, Object> completedPayload = Map.ofEntries(
                Map.entry("taskId", taskId),
                Map.entry("customerId", 42L),
                Map.entry("customerName", "Client"),
                Map.entry("agentName", "Agent"),
                Map.entry("score", 91),
                Map.entry("scoreAfter", 24),
                Map.entry("message", "Contacter le client"),
                Map.entry("strategy", "SUPPORT_CALL"),
                Map.entry("status", "DONE"),
                Map.entry("createdAt", createdAt),
                Map.entry("updatedAt", completedAt),
                Map.entry("completedAt", completedAt));
        String completedEvent = mapper.writeValueAsString(
                new DomainEvent(UUID.randomUUID(), "TASK_STATUS_UPDATED", completedAt, completedPayload));

        listener.onRetentionEvent(completedEvent, acknowledgment);

        RetentionTaskProjection updated = tasks.findById(taskId).orElseThrow();
        assertEquals("DONE", updated.getStatus());
        assertEquals(24, updated.getScoreAfter());
        assertEquals(completedAt, updated.getCompletedAt());
    }
}
