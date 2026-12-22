package com.pulsecrm.customer;

import com.fasterxml.jackson.databind.ObjectMapper;
import org.apache.kafka.clients.consumer.ConsumerRecord;
import org.springframework.kafka.annotation.KafkaListener;
import org.springframework.kafka.support.Acknowledgment;
import org.springframework.stereotype.Component;

import java.util.Map;

@Component
public class CustomerEventListener {
    private final ObjectMapper mapper;
    private final CustomerRepository customers;
    private final CustomerPredictionPublisher predictions;

    public CustomerEventListener(ObjectMapper mapper, CustomerRepository customers,
                                 CustomerPredictionPublisher predictions) {
        this.mapper = mapper;
        this.customers = customers;
        this.predictions = predictions;
    }

    @KafkaListener(topics = "interaction-events", groupId = "customer-service")
    public void onInteraction(String rawEvent, Acknowledgment acknowledgment) throws Exception {
        DomainEvent event = mapper.readValue(rawEvent, DomainEvent.class);
        if (!"COMPLAINT_CREATED".equals(event.type())) {
            acknowledgment.acknowledge();
            return;
        }
        Map<String, Object> payload = event.payload();
        Long customerId = ((Number) payload.get("customerId")).longValue();
        Customer customer = customers.findById(customerId)
                .orElseThrow(() -> new IllegalStateException("Customer not found for complaint event: " + customerId));
        long complaints30d = ((Number) payload.get("complaints30d")).longValue();
        String text = String.valueOf(payload.getOrDefault("text", ""));
        predictions.requestPrediction(customer, complaints30d, text,
                EventPublisher.derivedEventId(event.eventId(), "PREDICTION_REQUESTED"));
        acknowledgment.acknowledge();
    }
}
