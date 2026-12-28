package com.pulsecrm.customer;

import com.fasterxml.jackson.databind.ObjectMapper;
import org.springframework.kafka.annotation.KafkaListener;
import org.springframework.kafka.support.Acknowledgment;
import org.springframework.stereotype.Component;

@Component
public class PredictionEventListener {
    private final ObjectMapper mapper;
    private final ChurnService churn;
    private final CustomerCache cache;

    public PredictionEventListener(ObjectMapper mapper, ChurnService churn, CustomerCache cache) {
        this.mapper = mapper;
        this.churn = churn;
        this.cache = cache;
    }

    @KafkaListener(topics = "prediction-events", groupId = "customer-service")
    public void onPrediction(String rawEvent, Acknowledgment acknowledgment) throws Exception {
        DomainEvent event = mapper.readValue(rawEvent, DomainEvent.class);
        if ("CHURN_SCORE_UPDATED".equals(event.type())) {
            churn.applyPrediction(event.payload());
            long customerId = ((Number) event.payload().get("customerId")).longValue();
            cache.evictScore(customerId);
        }
        acknowledgment.acknowledge();
    }
}
