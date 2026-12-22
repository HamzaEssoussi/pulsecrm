package com.pulsecrm.notification;

import jakarta.validation.Valid;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.*;

import java.util.List;

@RestController
@RequestMapping("/api/notifications")
public class NotificationController {
    public record NotificationRequest(
            @NotNull @Min(1) Long taskId,
            @NotNull @Min(1) Long customerId,
            @NotBlank String customerName,
            @Min(0) int score,
            @NotBlank String message,
            String agentEmail) {}

    private final NotificationRepository notifications;
    private final NotificationService service;

    public NotificationController(NotificationRepository notifications, NotificationService service) {
        this.notifications = notifications;
        this.service = service;
    }

    @GetMapping
    public List<NotificationRecord> list() {
        return notifications.findAll();
    }

    @PostMapping
    @ResponseStatus(HttpStatus.ACCEPTED)
    public NotificationRecord create(@Valid @RequestBody NotificationRequest request) {
        return service.sendRetentionAlert(new NotificationService.NotificationRequest(
                request.taskId(),
                request.customerId(),
                request.customerName(),
                request.score(),
                request.message(),
                request.agentEmail()));
    }
}
