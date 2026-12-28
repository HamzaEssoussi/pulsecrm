package com.pulsecrm.notification;

import java.util.List;

import jakarta.validation.Valid;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import org.springframework.http.HttpStatus;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api")
public class NotificationAccessController {
    public record ManualNotification(
            @NotNull @Min(1) Long customerId,
            @NotBlank String type,
            @NotBlank String title,
            @NotBlank String message) {}

    private final NotificationRepository notifications;

    public NotificationAccessController(NotificationRepository notifications) {
        this.notifications = notifications;
    }

    @GetMapping("/me/notifications")
    public List<NotificationRecord> mine(@AuthenticationPrincipal Jwt jwt) {
        return notifications.findByCustomerIdOrderByCreatedAtDesc(customerId(jwt));
    }

    @GetMapping("/admin/notifications")
    public List<NotificationRecord> all() {
        return notifications.findAllByOrderByCreatedAtDesc();
    }

    @PostMapping("/admin/notifications")
    @ResponseStatus(HttpStatus.CREATED)
    public NotificationRecord create(@Valid @RequestBody ManualNotification request) {
        if (!List.of("NOTIFICATION", "RECOMMANDATION").contains(request.type())) {
            throw new org.springframework.web.server.ResponseStatusException(
                    HttpStatus.BAD_REQUEST, "Invalid notification type");
        }
        return notifications.save(new NotificationRecord(
                request.customerId(), request.type(), request.title(), request.message()));
    }

    private long customerId(Jwt jwt) {
        Object value = jwt.getClaim("customer_id");
        if (!(value instanceof Number id)) {
            throw new org.springframework.web.server.ResponseStatusException(
                    HttpStatus.FORBIDDEN, "Missing customer_id claim");
        }
        return id.longValue();
    }
}
