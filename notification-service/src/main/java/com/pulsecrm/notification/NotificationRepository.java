package com.pulsecrm.notification;

import org.springframework.data.jpa.repository.JpaRepository;

interface NotificationRepository extends JpaRepository<NotificationRecord, Long> {
    java.util.Optional<NotificationRecord> findByTaskId(Long taskId);
    java.util.List<NotificationRecord> findByCustomerIdOrderByCreatedAtDesc(Long customerId);
    java.util.List<NotificationRecord> findAllByOrderByCreatedAtDesc();
}
