package com.pulsecrm.retention;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.web.server.ResponseStatusException;

import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

@Service
public class RetentionTaskService {
    public record CreateTask(
            Long customerId,
            String customerName,
            String agentName,
            String agentEmail,
            int score,
            String message,
            RetentionStrategy strategy) {}

    private static final List<TaskStatus> ACTIVE_STATUSES = List.of(TaskStatus.OPEN, TaskStatus.IN_PROGRESS);

    private final RetentionTaskRepository tasks;
    private final EventPublisher events;
    private final int threshold;

    public RetentionTaskService(RetentionTaskRepository tasks, EventPublisher events,
                                @Value("${pulsecrm.alert-threshold}") int threshold) {
        this.tasks = tasks;
        this.events = events;
        this.threshold = threshold;
    }

    public RetentionTask createIfHighRisk(CreateTask request) {
        return createIfHighRisk(request, UUID.randomUUID());
    }

    public RetentionTask createFromPrediction(DomainEvent event) {
        Map<String, Object> payload = event.payload();
        int score = ((Number) payload.get("score")).intValue();
        if (score < threshold) {
            return null;
        }
        List<String> reasons = stringList(payload.get("reasons"));
        String customerName = stringValue(payload.get("customerName"), "Client " + payload.get("customerId"));
        String why = String.join(", ", reasons);
        String message = "Risque élevé de départ (" + score + "/100)"
                + (why.isBlank() ? "" : " — causes : " + why) + ". Contacter le client.";
        String claimType = stringValue(payload.get("claimType"), null);
        String recommendedOffer = stringValue(payload.get("recommendedOffer"), null);
        if (claimType != null && !claimType.isBlank()) {
            message += " Type de réclamation : " + claimType + ".";
        }
        if (Boolean.TRUE.equals(payload.get("isNegative"))
                && recommendedOffer != null && !recommendedOffer.isBlank()) {
            message += " Offre recommandée : " + recommendedOffer;
        }
        return createIfHighRisk(new CreateTask(
                ((Number) payload.get("customerId")).longValue(),
                customerName,
                stringValue(payload.get("agentName"), null),
                stringValue(payload.get("agentEmail"), null),
                score,
                message,
                strategyFor(reasons)), event.eventId());
    }

    private RetentionTask createIfHighRisk(CreateTask request, UUID sourceEventId) {
        if (request.score() < threshold) {
            throw new ResponseStatusException(HttpStatus.UNPROCESSABLE_ENTITY,
                    "Retention tasks require a score at or above the alert threshold");
        }
        if (sourceEventId != null) {
            var duplicate = tasks.findBySourceEventId(sourceEventId.toString());
            if (duplicate.isPresent()) {
                publishTaskEvents(duplicate.get(), sourceEventId);
                return duplicate.get();
            }
        }
        var existing = tasks.findFirstByCustomerIdAndStatusInOrderByCreatedAtDesc(
                request.customerId(), ACTIVE_STATUSES);
        if (existing.isPresent()) {
            return existing.get();
        }

        RetentionTask task = tasks.save(new RetentionTask(
                request.customerId(),
                request.customerName(),
                request.agentName(),
                request.agentEmail(),
                request.score(),
                request.message(),
                request.strategy(),
                sourceEventId == null ? null : sourceEventId.toString()));
        RetentionTask saved = tasks.saveAndFlush(task);
        publishTaskEvents(saved, sourceEventId);
        return saved;
    }

    public List<RetentionTask> list(TaskStatus status) {
        return status == null
                ? tasks.findAllByOrderByCreatedAtDesc()
                : tasks.findByStatusOrderByCreatedAtDesc(status);
    }

    public List<RetentionTask> forCustomer(Long customerId) {
        return tasks.findByCustomerIdOrderByCreatedAtDesc(customerId);
    }

    public RetentionTask updateStatus(Long taskId, TaskStatus requestedStatus, Integer scoreAfter) {
        RetentionTask task = tasks.findById(taskId)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND));
        TaskStatus current = task.getStatus();
        if (current == requestedStatus) {
            return task;
        }
        boolean validTransition = (current == TaskStatus.OPEN && requestedStatus == TaskStatus.IN_PROGRESS)
                || (current == TaskStatus.IN_PROGRESS
                && (requestedStatus == TaskStatus.DONE || requestedStatus == TaskStatus.FAILED));
        if (!validTransition) {
            throw new ResponseStatusException(HttpStatus.CONFLICT,
                    "Allowed transitions are OPEN -> IN_PROGRESS -> DONE or FAILED");
        }
        if (requestedStatus == TaskStatus.DONE && scoreAfter == null) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST,
                    "scoreAfter is required when completing a retention task");
        }

        task.changeStatus(requestedStatus, scoreAfter);
        RetentionTask updated = tasks.saveAndFlush(task);
        Map<String, Object> payload = taskPayload(updated);
        UUID eventId = UUID.nameUUIDFromBytes(
                (updated.getId() + ":TASK_STATUS_UPDATED:" + updated.getUpdatedAt())
                        .getBytes(StandardCharsets.UTF_8));
        events.publish(eventId, updated.getCustomerId().toString(), "TASK_STATUS_UPDATED", payload);
        return updated;
    }

    private void publishTaskEvents(RetentionTask task, UUID sourceEventId) {
        UUID baseId = sourceEventId == null
                ? UUID.nameUUIDFromBytes(("retention-task:" + task.getId()).getBytes(StandardCharsets.UTF_8))
                : sourceEventId;
        events.publish(EventPublisher.derivedEventId(baseId, "TASK_CREATED"),
                task.getCustomerId().toString(), "TASK_CREATED", taskPayload(task));
        events.publish(EventPublisher.derivedEventId(baseId, "HIGH_CHURN_RISK_DETECTED"),
                task.getCustomerId().toString(), "HIGH_CHURN_RISK_DETECTED", taskPayload(task));
    }

    private static Map<String, Object> taskPayload(RetentionTask task) {
        Map<String, Object> payload = new LinkedHashMap<>();
        payload.put("taskId", task.getId());
        payload.put("customerId", task.getCustomerId());
        payload.put("customerName", task.getCustomerName());
        payload.put("agentName", task.getAgentName());
        payload.put("agentEmail", task.getAgentEmail());
        payload.put("score", task.getScore());
        payload.put("scoreAfter", task.getScoreAfter());
        payload.put("message", task.getMessage());
        payload.put("strategy", task.getStrategy().name());
        payload.put("status", task.getStatus().name());
        payload.put("createdAt", task.getCreatedAt());
        payload.put("updatedAt", task.getUpdatedAt());
        payload.put("completedAt", task.getCompletedAt());
        return payload;
    }

    private static RetentionStrategy strategyFor(List<String> reasons) {
        if (reasons.contains("factures impayées")) {
            return RetentionStrategy.COMMERCIAL_GESTURE;
        }
        if (reasons.contains("réclamations récentes") || reasons.contains("sentiment négatif")) {
            return RetentionStrategy.SUPPORT_CALL;
        }
        return RetentionStrategy.COMMERCIAL_OFFER;
    }

    private static List<String> stringList(Object value) {
        return value instanceof List<?> values
                ? values.stream().map(String::valueOf).toList()
                : List.of();
    }

    private static String stringValue(Object value, String fallback) {
        return value == null ? fallback : String.valueOf(value);
    }
}
