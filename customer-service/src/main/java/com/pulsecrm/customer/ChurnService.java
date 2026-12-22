package com.pulsecrm.customer;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Instant;
import java.util.List;
import java.util.Map;

@Service
public class ChurnService {
    private final CustomerRepository customers;

    public ChurnService(CustomerRepository customers) {
        this.customers = customers;
    }

    @Transactional
    public void applyPrediction(Map<String, Object> prediction) {
        Long customerId = ((Number) prediction.get("customerId")).longValue();
        Customer customer = customers.findById(customerId)
                .orElseThrow(() -> new IllegalStateException("Customer not found for prediction: " + customerId));
        customer.setChurnScore(((Number) prediction.get("score")).intValue());
        customer.setRiskLevel(String.valueOf(prediction.get("level")));
        customer.setPredictionModelUsed((Boolean) prediction.get("modelUsed"));
        customer.setPredictionSource(String.valueOf(prediction.getOrDefault("source", "groq")));
        customer.setModelProbability(numberOrNull(prediction.get("modelProbability")));
        customer.setPredictionReasons(String.join(", ", stringList(prediction.get("reasons"))));
        customer.setPredictionUpdatedAt(Instant.now());
        Object rawSentiment = prediction.get("sentiment");
        if (rawSentiment instanceof Map<?, ?> sentiment) {
            customer.setSentimentLabel(String.valueOf(sentiment.get("label")));
            customer.setSentimentScore(((Number) sentiment.get("score")).doubleValue());
            customer.setSentimentConfidence(((Number) sentiment.get("confidence")).doubleValue());
        }
        customers.save(customer);
    }

    private static Double numberOrNull(Object value) {
        return value instanceof Number number ? number.doubleValue() : null;
    }

    private static List<String> stringList(Object value) {
        return value instanceof List<?> values
                ? values.stream().map(String::valueOf).toList()
                : List.of();
    }
}
