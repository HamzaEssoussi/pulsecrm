package com.pulsecrm.notification;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.mail.MailException;
import org.springframework.mail.SimpleMailMessage;
import org.springframework.mail.javamail.JavaMailSender;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.LinkedHashSet;
import java.util.Set;

@Service
public class NotificationService {
    private static final Logger logger = LoggerFactory.getLogger(NotificationService.class);

    public record NotificationRequest(
            Long taskId,
            Long customerId,
            String customerName,
            int score,
            String message,
            String agentEmail) {}

    private final NotificationRepository notifications;
    private final JavaMailSender mailSender;
    private final String sender;
    private final String managerEmail;

    public NotificationService(NotificationRepository notifications, JavaMailSender mailSender,
                               @Value("${pulsecrm.mail-from}") String sender,
                               @Value("${pulsecrm.manager-email}") String managerEmail) {
        this.notifications = notifications;
        this.mailSender = mailSender;
        this.sender = sender;
        this.managerEmail = managerEmail;
    }

    @Transactional
    public NotificationRecord sendRetentionAlert(NotificationRequest request) {
        var existing = notifications.findByTaskId(request.taskId());
        if (existing.isPresent()) {
            return existing.get();
        }
        Set<String> recipients = new LinkedHashSet<>();
        if (request.agentEmail() != null && !request.agentEmail().isBlank()) {
            recipients.add(request.agentEmail());
        }
        if (managerEmail != null && !managerEmail.isBlank()) {
            recipients.add(managerEmail);
        }
        if (recipients.isEmpty()) {
            throw new IllegalStateException("A notification recipient must be configured");
        }

        String subject = "PulseCRM : risque élevé pour " + request.customerName();
        String body = "Client " + request.customerId() + " — " + request.customerName()
                + " : risque " + request.score() + "/100.\n"
                + request.message() + "\n"
                + "Intervention recommandée.";
        NotificationRecord notification = notifications.save(new NotificationRecord(
                request.taskId(),
                request.customerId(),
                String.join(",", recipients),
                subject,
                body));

        SimpleMailMessage message = new SimpleMailMessage();
        message.setFrom(sender);
        message.setTo(recipients.toArray(String[]::new));
        message.setSubject(subject);
        message.setText(body);
        try {
            mailSender.send(message);
            notification.markSent();
        } catch (MailException error) {
            logger.error("Could not send notification for retention task {}", request.taskId(), error);
            notification.markFailed(error.getMessage());
        }
        return notifications.save(notification);
    }
}
