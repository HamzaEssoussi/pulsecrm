package com.pulsecrm.interaction;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

import java.time.Instant;

@Entity
@Table(name = "retention_task_projection")
public class RetentionTaskProjection {
    @Id
    private Long taskId;
    private Long customerId;
    private String customerName;
    private String agentName;
    private int score;
    private Integer scoreAfter;
    @Column(length = 2000)
    private String message;
    private String strategy;
    private String status;
    private Instant createdAt;
    private Instant updatedAt;
    private Instant completedAt;

    protected RetentionTaskProjection() {}

    public RetentionTaskProjection(Long taskId, Long customerId, String customerName, String agentName,
                                   int score, Integer scoreAfter, String message, String strategy,
                                   String status, Instant createdAt, Instant updatedAt, Instant completedAt) {
        this.taskId = taskId;
        this.customerId = customerId;
        this.customerName = customerName;
        this.agentName = agentName;
        this.score = score;
        this.scoreAfter = scoreAfter;
        this.message = message;
        this.strategy = strategy;
        this.status = status;
        this.createdAt = createdAt;
        this.updatedAt = updatedAt;
        this.completedAt = completedAt;
    }

    public Long getTaskId() { return taskId; }
    public Long getCustomerId() { return customerId; }
    public String getCustomerName() { return customerName; }
    public String getAgentName() { return agentName; }
    public int getScore() { return score; }
    public Integer getScoreAfter() { return scoreAfter; }
    public String getMessage() { return message; }
    public String getStrategy() { return strategy; }
    public String getStatus() { return status; }
    public Instant getCreatedAt() { return createdAt; }
    public Instant getUpdatedAt() { return updatedAt; }
    public Instant getCompletedAt() { return completedAt; }

    public void update(Long customerId, String customerName, String agentName, int score,
                      Integer scoreAfter, String message, String strategy, String status,
                      Instant createdAt, Instant updatedAt, Instant completedAt) {
        this.customerId = customerId;
        this.customerName = customerName;
        this.agentName = agentName;
        this.score = score;
        this.scoreAfter = scoreAfter;
        this.message = message;
        this.strategy = strategy;
        this.status = status;
        this.createdAt = createdAt;
        this.updatedAt = updatedAt;
        this.completedAt = completedAt;
    }
}
