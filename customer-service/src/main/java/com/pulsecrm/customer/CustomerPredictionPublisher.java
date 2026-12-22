package com.pulsecrm.customer;

import org.springframework.stereotype.Component;

import java.nio.charset.StandardCharsets;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.UUID;

@Component
public class CustomerPredictionPublisher {
    private final EventPublisher events;

    public CustomerPredictionPublisher(EventPublisher events) {
        this.events = events;
    }

    public void customerCreated(Customer customer) {
        Map<String, Object> profile = new LinkedHashMap<>();
        profile.put("customerId", customer.getId());
        profile.put("customerName", customer.getName());
        profile.put("agentName", customer.getAgentName());
        profile.put("agentEmail", customer.getAgentEmail());
        profile.put("plan", customer.getPlan());
        profile.put("tenureMonths", customer.getTenureMonths());
        profile.put("monthlyCharges", customer.getMonthlyCharges());
        profile.put("contractType", customer.getContractType());
        profile.put("usageDropPct", customer.getUsageDropPct());
        profile.put("unpaidInvoices", customer.getUnpaidInvoices());
        profile.put("ignoredOffers", customer.getIgnoredOffers());
        UUID createdEventId = UUID.nameUUIDFromBytes(
                ("CUSTOMER_CREATED:" + customer.getId()).getBytes(StandardCharsets.UTF_8));
        events.publish("customer-events", customer.getId().toString(), createdEventId, "CUSTOMER_CREATED", profile);
        requestPrediction(customer, 0, "",
                EventPublisher.derivedEventId(createdEventId, "PREDICTION_REQUESTED"));
    }

    public void requestPrediction(Customer customer, long complaints30d, String lastComment) {
        Map<String, Object> payload = new LinkedHashMap<>();
        payload.put("customerId", customer.getId());
        payload.put("customerName", customer.getName());
        payload.put("agentName", customer.getAgentName());
        payload.put("agentEmail", customer.getAgentEmail());
        payload.put("plan", customer.getPlan());
        payload.put("previousScore", customer.getChurnScore());
        payload.put("complaints30d", complaints30d);
        payload.put("lastComment", lastComment == null ? "" : lastComment);
        payload.put("usageDropPct", customer.getUsageDropPct());
        payload.put("unpaidInvoices", customer.getUnpaidInvoices());
        payload.put("ignoredOffers", customer.getIgnoredOffers());
        payload.put("tenureMonths", customer.getTenureMonths());
        payload.put("monthlyCharges", customer.getMonthlyCharges());
        payload.put("contractType", customer.getContractType());
        events.publish("customer-events", customer.getId().toString(), "PREDICTION_REQUESTED", payload);
    }

    public void requestPrediction(Customer customer, long complaints30d, String lastComment, UUID eventId) {
        Map<String, Object> payload = new LinkedHashMap<>();
        payload.put("customerId", customer.getId());
        payload.put("customerName", customer.getName());
        payload.put("agentName", customer.getAgentName());
        payload.put("agentEmail", customer.getAgentEmail());
        payload.put("plan", customer.getPlan());
        payload.put("previousScore", customer.getChurnScore());
        payload.put("complaints30d", complaints30d);
        payload.put("lastComment", lastComment == null ? "" : lastComment);
        payload.put("usageDropPct", customer.getUsageDropPct());
        payload.put("unpaidInvoices", customer.getUnpaidInvoices());
        payload.put("ignoredOffers", customer.getIgnoredOffers());
        payload.put("tenureMonths", customer.getTenureMonths());
        payload.put("monthlyCharges", customer.getMonthlyCharges());
        payload.put("contractType", customer.getContractType());
        events.publish("customer-events", customer.getId().toString(), eventId, "PREDICTION_REQUESTED", payload);
    }
}
