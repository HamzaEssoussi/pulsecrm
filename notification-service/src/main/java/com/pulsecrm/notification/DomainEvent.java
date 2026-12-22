package com.pulsecrm.notification;

import java.time.Instant;
import java.util.Map;
import java.util.UUID;

public record DomainEvent(UUID eventId, String type, Instant timestamp, Map<String, Object> payload) {}
