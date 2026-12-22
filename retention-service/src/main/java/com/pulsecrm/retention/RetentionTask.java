package com.pulsecrm.retention;

import jakarta.persistence.*;
import java.time.Instant;

@Entity
@Table(name = "retention_task")
public class RetentionTask {
    @Id @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;
    private Long customerId;
    private String customerName;
    private String agentName;
    private String agentEmail;
    private int score;
    @Column(unique = true, length = 36)
    private String sourceEventId;
    private Integer scoreAfter;
    @Enumerated(EnumType.STRING)
    private RetentionStrategy strategy;
    @Column(length = 2000)
    private String message;
    @Enumerated(EnumType.STRING)
    private TaskStatus status = TaskStatus.OPEN;
    private Instant createdAt = Instant.now();
    private Instant updatedAt = Instant.now();
    private Instant completedAt;

    public RetentionTask() {}

    public RetentionTask(Long customerId, String customerName, String agentName, String agentEmail,
                         int score, String message, RetentionStrategy strategy, String sourceEventId) {
        this.customerId = customerId;
        this.customerName = customerName;
        this.agentName = agentName;
        this.agentEmail = agentEmail;
        this.score = score;
        this.message = message;
        this.strategy = strategy;
        this.sourceEventId = sourceEventId;
    }

    public void changeStatus(TaskStatus status, Integer scoreAfter) {
        this.status = status;
        this.updatedAt = Instant.now();
        if (scoreAfter != null) {
            this.scoreAfter = scoreAfter;
        }
        if (status == TaskStatus.DONE || status == TaskStatus.FAILED) {
            this.completedAt = updatedAt;
        }
    }

    public Long getId() { return id; }
    public Long getCustomerId() { return customerId; }
    public String getCustomerName() { return customerName; }
    public String getAgentName() { return agentName; }
    public String getAgentEmail() { return agentEmail; }
    public int getScore() { return score; }
    public String getSourceEventId() { return sourceEventId; }
    public Integer getScoreAfter() { return scoreAfter; }
    public RetentionStrategy getStrategy() { return strategy; }
    public String getMessage() { return message; }
    public TaskStatus getStatus() { return status; }
    public Instant getCreatedAt() { return createdAt; }
    public Instant getUpdatedAt() { return updatedAt; }
    public Instant getCompletedAt() { return completedAt; }
}
