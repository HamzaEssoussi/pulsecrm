package com.pulsecrm.interaction;

import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Positive;
import jakarta.validation.constraints.PositiveOrZero;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.server.ResponseStatusException;

import java.time.Instant;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Map;

@RestController
@RequestMapping("/api/customers/{customerId}")
public class InteractionController {
    public record CallRequest(
            @PositiveOrZero Integer durationSeconds,
            @NotBlank String summary,
            @NotNull InteractionOutcome outcome) {}
    public record EmailRequest(
            @NotBlank String recipient,
            @NotBlank String subject,
            @NotBlank String body,
            @NotNull InteractionOutcome outcome) {}
    public record OfferRequest(@NotBlank String title, @NotBlank String description) {}
    public record OfferResponseRequest(@NotNull InteractionOutcome response) {}
    public record TimelineItem(
            String type,
            Long id,
            Instant timestamp,
            String summary,
            String outcome,
            String status) {}

    private final CallRepository calls;
    private final ComplaintRepository complaints;
    private final EmailRepository emails;
    private final OfferRepository offers;
    private final OfferResponseRepository responses;
    private final RetentionTaskProjectionRepository retentionTasks;
    private final EventPublisher events;

    public InteractionController(CallRepository calls, ComplaintRepository complaints, EmailRepository emails,
                                 OfferRepository offers, OfferResponseRepository responses,
                                 RetentionTaskProjectionRepository retentionTasks, EventPublisher events) {
        this.calls = calls;
        this.complaints = complaints;
        this.emails = emails;
        this.offers = offers;
        this.responses = responses;
        this.retentionTasks = retentionTasks;
        this.events = events;
    }

    @PostMapping("/calls")
    @ResponseStatus(HttpStatus.CREATED)
    public Call createCall(@PathVariable @Positive Long customerId, @Valid @RequestBody CallRequest request) {
        Call call = calls.save(new Call(customerId, request.durationSeconds(), request.summary(), request.outcome()));
        Map<String, Object> payload = new java.util.LinkedHashMap<>();
        payload.put("customerId", customerId);
        payload.put("callId", call.getId());
        payload.put("summary", call.getSummary());
        payload.put("outcome", call.getOutcome().name());
        payload.put("durationSeconds", call.getDurationSeconds());
        events.publish(customerId.toString(), "CALL_CREATED", call.getId(), payload);
        return call;
    }

    @PostMapping("/emails")
    @ResponseStatus(HttpStatus.CREATED)
    public Email createEmail(@PathVariable @Positive Long customerId, @Valid @RequestBody EmailRequest request) {
        Email email = emails.save(new Email(customerId, request.recipient(), request.subject(),
                request.body(), request.outcome()));
        events.publish(customerId.toString(), "EMAIL_CREATED", email.getId(),
                Map.of("customerId", customerId, "emailId", email.getId(), "subject", email.getSubject(),
                        "recipient", email.getRecipient(), "outcome", email.getOutcome().name()));
        return email;
    }

    @PostMapping("/offers")
    @ResponseStatus(HttpStatus.CREATED)
    public Offer createOffer(@PathVariable @Positive Long customerId, @Valid @RequestBody OfferRequest request) {
        Offer offer = offers.save(new Offer(customerId, request.title(), request.description()));
        events.publish(customerId.toString(), "OFFER_CREATED", offer.getId(),
                Map.of("customerId", customerId, "offerId", offer.getId(), "title", offer.getTitle()));
        return offer;
    }

    @PostMapping("/offers/{offerId}/responses")
    @ResponseStatus(HttpStatus.CREATED)
    public OfferResponse respondToOffer(@PathVariable @Positive Long customerId,
                                        @PathVariable @Positive Long offerId,
                                        @Valid @RequestBody OfferResponseRequest request) {
        Offer offer = offers.findById(offerId)
                .filter(existing -> existing.getCustomerId().equals(customerId))
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND));
        offer.recordResponse(request.response());
        offers.save(offer);
        OfferResponse response = responses.save(new OfferResponse(offerId, customerId, request.response()));
        events.publish(customerId.toString(), "OFFER_RESPONSE_CREATED", response.getId(),
                Map.of("customerId", customerId, "offerId", offerId, "responseId", response.getId(),
                        "response", request.response().name()));
        return response;
    }

    @GetMapping("/timeline")
    public List<TimelineItem> timeline(@PathVariable @Positive Long customerId) {
        List<TimelineItem> items = new ArrayList<>();
        for (Complaint complaint : complaints.findByCustomerIdOrderByCreatedAtDesc(customerId)) {
            items.add(new TimelineItem("COMPLAINT", complaint.getId(), complaint.getCreatedAt(),
                    complaint.getText(), null, null));
        }
        for (Call call : calls.findByCustomerIdOrderByStartedAtDesc(customerId)) {
            items.add(new TimelineItem("CALL", call.getId(), call.getStartedAt(),
                    call.getSummary(), call.getOutcome().name(), null));
        }
        for (Email email : emails.findByCustomerIdOrderBySentAtDesc(customerId)) {
            items.add(new TimelineItem("EMAIL", email.getId(), email.getSentAt(),
                    email.getSubject() + " — " + email.getBody(),
                    email.getOutcome().name(), null));
        }
        for (Offer offer : offers.findByCustomerIdOrderByCreatedAtDesc(customerId)) {
            items.add(new TimelineItem("OFFER", offer.getId(), offer.getCreatedAt(),
                    offer.getTitle() + " — " + offer.getDescription(), null, offer.getStatus()));
        }
        for (OfferResponse response : responses.findByCustomerIdOrderByCreatedAtDesc(customerId)) {
            items.add(new TimelineItem("OFFER_RESPONSE", response.getId(), response.getCreatedAt(),
                    "Réponse à l'offre " + response.getOfferId(), response.getResponse().name(), null));
        }
        for (RetentionTaskProjection task : retentionTasks.findByCustomerIdOrderByCreatedAtDesc(customerId)) {
            items.add(new TimelineItem("RETENTION_TASK", task.getTaskId(), task.getCreatedAt(),
                    task.getMessage() + " · stratégie : " + task.getStrategy() + " · score avant : " + task.getScore(),
                    null, task.getStatus()));
            if (task.getCompletedAt() != null) {
                items.add(new TimelineItem("RETENTION_TASK_COMPLETED", task.getTaskId(), task.getCompletedAt(),
                        task.getMessage() + " · score après : "
                                + (task.getScoreAfter() == null ? "non renseigné" : task.getScoreAfter()),
                        task.getStatus(), task.getStatus()));
            }
        }
        return items.stream()
                .sorted(Comparator.comparing(TimelineItem::timestamp).reversed())
                .toList();
    }
}
