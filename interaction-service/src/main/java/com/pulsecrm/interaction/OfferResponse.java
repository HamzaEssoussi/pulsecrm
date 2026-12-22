package com.pulsecrm.interaction;

import jakarta.persistence.*;
import java.time.Instant;

@Entity
@Table(name = "offer_response")
public class OfferResponse {
    @Id @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;
    private Long offerId;
    private Long customerId;
    @Enumerated(EnumType.STRING)
    private InteractionOutcome response;
    private Instant createdAt = Instant.now();

    public OfferResponse() {}
    public OfferResponse(Long offerId, Long customerId, InteractionOutcome response) {
        this.offerId = offerId;
        this.customerId = customerId;
        this.response = response;
    }

    public Long getId() { return id; }
    public Long getOfferId() { return offerId; }
    public Long getCustomerId() { return customerId; }
    public InteractionOutcome getResponse() { return response; }
    public Instant getCreatedAt() { return createdAt; }
}
