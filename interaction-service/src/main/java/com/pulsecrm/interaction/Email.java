package com.pulsecrm.interaction;

import jakarta.persistence.*;
import java.time.Instant;

@Entity
@Table(name = "customer_email")
public class Email {
    @Id @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;
    private Long customerId;
    private String subject;
    private String recipient;
    @Column(length = 5000)
    private String body;
    private Instant sentAt = Instant.now();
    @Enumerated(EnumType.STRING)
    private InteractionOutcome outcome = InteractionOutcome.NO_RESPONSE;

    public Email() {}
    public Email(Long customerId, String recipient, String subject, String body, InteractionOutcome outcome) {
        this.customerId = customerId;
        this.recipient = recipient;
        this.subject = subject;
        this.body = body;
        this.outcome = outcome;
    }

    public Long getId() { return id; }
    public Long getCustomerId() { return customerId; }
    public String getSubject() { return subject; }
    public String getRecipient() { return recipient; }
    public String getBody() { return body; }
    public Instant getSentAt() { return sentAt; }
    public InteractionOutcome getOutcome() { return outcome; }
}
