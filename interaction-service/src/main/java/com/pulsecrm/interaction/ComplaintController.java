package com.pulsecrm.interaction;

import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Positive;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.*;

import java.time.Duration;
import java.time.Instant;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

@RestController
@RequestMapping("/api/customers/{customerId}/complaints")
public class ComplaintController {
    public record ComplaintRequest(@NotBlank String text) {}
    public record ComplaintSummary(long complaints30d, String lastComment) {}

    private final ComplaintRepository complaints;
    private final EventPublisher events;

    public ComplaintController(ComplaintRepository complaints, EventPublisher events) {
        this.complaints = complaints;
        this.events = events;
    }

    @GetMapping
    public List<Complaint> history(@PathVariable @Positive Long customerId) {
        return complaints.findByCustomerIdOrderByCreatedAtDesc(customerId);
    }

    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    public Complaint create(@PathVariable @Positive Long customerId,
                            @Valid @RequestBody ComplaintRequest request) {
        return createForCustomer(customerId, request);
    }

    Complaint createForCustomer(Long customerId, ComplaintRequest request) {
        Complaint complaint = complaints.save(new Complaint(customerId, request.text()));
        Map<String, Object> payload = new LinkedHashMap<>();
        payload.put("customerId", customerId);
        payload.put("complaintId", complaint.getId());
        payload.put("text", complaint.getText());
        payload.put("occurredAt", complaint.getCreatedAt());
        payload.put("complaints30d", complaints.countByCustomerIdAndCreatedAtAfter(
                customerId, Instant.now().minus(Duration.ofDays(30))));
        events.publish(customerId.toString(), "COMPLAINT_CREATED", complaint.getId(), payload);
        return complaint;
    }

    @GetMapping("/summary")
    public ComplaintSummary summary(@PathVariable @Positive Long customerId) {
        Instant since = Instant.now().minus(Duration.ofDays(30));
        String lastComment = complaints.findFirstByCustomerIdOrderByCreatedAtDesc(customerId)
                .map(Complaint::getText)
                .orElse("");
        return new ComplaintSummary(
                complaints.countByCustomerIdAndCreatedAtAfter(customerId, since),
                lastComment);
    }
}
