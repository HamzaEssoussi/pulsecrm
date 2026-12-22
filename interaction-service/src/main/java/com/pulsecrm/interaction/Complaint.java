package com.pulsecrm.interaction;

import jakarta.persistence.*;
import java.time.Instant;

@Entity
public class Complaint {
    @Id @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;
    private Long customerId;
    @Column(length = 2000)
    private String text;
    private Instant createdAt = Instant.now();

    public Complaint() {}
    public Complaint(Long customerId, String text) { this.customerId = customerId; this.text = text; }

    public Long getId() { return id; }
    public Long getCustomerId() { return customerId; }
    public String getText() { return text; }
    public Instant getCreatedAt() { return createdAt; }
}
