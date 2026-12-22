package com.pulsecrm.notification;

import com.fasterxml.jackson.databind.ObjectMapper;
import org.springframework.kafka.annotation.KafkaListener;
import org.springframework.kafka.support.Acknowledgment;
import org.springframework.stereotype.Component;

import java.util.Map;

@Component
public class NotificationEventListener {
    private final ObjectMapper mapper;
    private final NotificationService notifications;

    public NotificationEventListener(ObjectMapper mapper, NotificationService notifications) {
        this.mapper = mapper;
        this.notifications = notifications;
    }

    @KafkaListener(topics = "retention-events", groupId = "notification-service")
    public void onRetentionEvent(String rawEvent, Acknowledgment acknowledgment) throws Exception {
        DomainEvent event = mapper.readValue(rawEvent, DomainEvent.class);
        if ("HIGH_CHURN_RISK_DETECTED".equals(event.type())) {
            Map<String, Object> payload = event.payload();
            notifications.sendRetentionAlert(new NotificationService.NotificationRequest(
                    ((Number) payload.get("taskId")).longValue(),
                    ((Number) payload.get("customerId")).longValue(),
                    String.valueOf(payload.get("customerName")),
                    ((Number) payload.get("score")).intValue(),
                    String.valueOf(payload.get("message")) + " Stratégie : " + payload.get("strategy"),
                    payload.get("agentEmail") == null ? null : String.valueOf(payload.get("agentEmail"))));
        }
        acknowledgment.acknowledge();
    }
}
