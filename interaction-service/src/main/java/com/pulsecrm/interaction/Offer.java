package com.pulsecrm.interaction;

import jakarta.persistence.*;
import java.time.Instant;

@Entity
@Table(name = "customer_offer")
public class Offer {
    @Id @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;
    private Long customerId;
    private String title;
    @Column(length = 2000)
    private String description;
    private String status = "PROPOSED";
    private Instant createdAt = Instant.now();

    public Offer() {}
    public Offer(Long customerId, String title, String description) {
        this.customerId = customerId;
        this.title = title;
        this.description = description;
    }

    public void recordResponse(InteractionOutcome outcome) {
        this.status = outcome.name();
    }

    public Long getId() { return id; }
    public Long getCustomerId() { return customerId; }
    public String getTitle() { return title; }
    public String getDescription() { return description; }
    public String getStatus() { return status; }
    public Instant getCreatedAt() { return createdAt; }
}
