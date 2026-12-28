package com.pulsecrm.notification;

import jakarta.persistence.*;
import java.time.Instant;

@Entity
@Table(name = "notification_record")
public class NotificationRecord {
    @Id @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;
    @Column(unique = true)
    private Long taskId;
    private Long customerId;
    private String type = "NOTIFICATION";
    @Column(length = 1000)
    private String recipients;
    private String subject;
    @Column(length = 4000)
    private String body;
    private String status = "PENDING";
    @Column(length = 1000)
    private String errorMessage;
    private Instant createdAt = Instant.now();
    private Instant sentAt;

    public NotificationRecord() {}

    public NotificationRecord(Long taskId, Long customerId, String recipients, String subject, String body) {
        this.taskId = taskId;
        this.customerId = customerId;
        this.recipients = recipients;
        this.subject = subject;
        this.body = body;
    }

    public NotificationRecord(Long customerId, String type, String subject, String body) {
        this.customerId = customerId;
        this.type = type;
        this.recipients = "";
        this.subject = subject;
        this.body = body;
        this.status = "CREATED";
    }

    public void markSent() {
        status = "SENT";
        sentAt = Instant.now();
        errorMessage = null;
    }

    public void markFailed(String error) {
        status = "FAILED";
        errorMessage = error;
    }

    public Long getId() { return id; }
    public Long getTaskId() { return taskId; }
    public Long getCustomerId() { return customerId; }
    public String getType() { return type; }
    public String getRecipients() { return recipients; }
    public String getSubject() { return subject; }
    public String getBody() { return body; }
    public String getStatus() { return status; }
    public String getErrorMessage() { return errorMessage; }
    public Instant getCreatedAt() { return createdAt; }
    public Instant getSentAt() { return sentAt; }
}
