package com.pulsecrm.retention;

import org.springframework.data.jpa.repository.JpaRepository;
import java.util.Collection;
import java.util.List;
import java.util.Optional;

interface RetentionTaskRepository extends JpaRepository<RetentionTask, Long> {
    java.util.Optional<RetentionTask> findBySourceEventId(String sourceEventId);
    Optional<RetentionTask> findFirstByCustomerIdAndStatusInOrderByCreatedAtDesc(
            Long customerId, Collection<TaskStatus> statuses);
    List<RetentionTask> findAllByOrderByCreatedAtDesc();
    List<RetentionTask> findByStatusOrderByCreatedAtDesc(TaskStatus status);
    List<RetentionTask> findByCustomerIdOrderByCreatedAtDesc(Long customerId);
}
