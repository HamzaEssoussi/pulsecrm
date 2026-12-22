package com.pulsecrm.retention;

import com.fasterxml.jackson.databind.ObjectMapper;
import org.springframework.kafka.annotation.KafkaListener;
import org.springframework.kafka.support.Acknowledgment;
import org.springframework.stereotype.Component;

@Component
public class PredictionEventListener {
    private final ObjectMapper mapper;
    private final RetentionTaskService tasks;

    public PredictionEventListener(ObjectMapper mapper, RetentionTaskService tasks) {
        this.mapper = mapper;
        this.tasks = tasks;
    }

    @KafkaListener(topics = "prediction-events", groupId = "retention-service")
    public void onPrediction(String rawEvent, Acknowledgment acknowledgment) throws Exception {
        DomainEvent event = mapper.readValue(rawEvent, DomainEvent.class);
        if ("CHURN_SCORE_UPDATED".equals(event.type())) {
            tasks.createFromPrediction(event);
        }
        acknowledgment.acknowledge();
    }
}
