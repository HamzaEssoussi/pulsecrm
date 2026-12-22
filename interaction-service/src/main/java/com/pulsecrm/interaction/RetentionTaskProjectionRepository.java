package com.pulsecrm.interaction;

import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;

public interface RetentionTaskProjectionRepository extends JpaRepository<RetentionTaskProjection, Long> {
    List<RetentionTaskProjection> findByCustomerIdOrderByCreatedAtDesc(Long customerId);
}
