package com.pulsecrm.interaction;

import jakarta.persistence.*;
import java.time.Instant;

@Entity
@Table(name = "customer_call")
public class Call {
    @Id @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;
    private Long customerId;
    private Instant startedAt = Instant.now();
    private Integer durationSeconds;
    @Column(length = 2000)
    private String summary;
    @Enumerated(EnumType.STRING)
    private InteractionOutcome outcome = InteractionOutcome.NO_RESPONSE;

    public Call() {}
    public Call(Long customerId, Integer durationSeconds, String summary, InteractionOutcome outcome) {
        this.customerId = customerId;
        this.durationSeconds = durationSeconds;
        this.summary = summary;
        this.outcome = outcome;
    }

    public Long getId() { return id; }
    public Long getCustomerId() { return customerId; }
    public Instant getStartedAt() { return startedAt; }
    public Integer getDurationSeconds() { return durationSeconds; }
    public String getSummary() { return summary; }
    public InteractionOutcome getOutcome() { return outcome; }
}
