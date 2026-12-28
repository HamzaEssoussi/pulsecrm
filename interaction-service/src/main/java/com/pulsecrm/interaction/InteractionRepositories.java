package com.pulsecrm.interaction;

import org.springframework.data.jpa.repository.JpaRepository;
import java.time.Instant;
import java.util.List;
import java.util.Optional;

interface ComplaintRepository extends JpaRepository<Complaint, Long> {
    List<Complaint> findByCustomerIdOrderByCreatedAtDesc(Long customerId);
    List<Complaint> findAllByOrderByCreatedAtDesc();
    long countByStatus(String status);
    long countByCustomerIdAndCreatedAtAfter(Long customerId, Instant after);
    Optional<Complaint> findFirstByCustomerIdOrderByCreatedAtDesc(Long customerId);
    Optional<Complaint> findByIdAndCustomerId(Long id, Long customerId);
}

interface CallRepository extends JpaRepository<Call, Long> {
    List<Call> findByCustomerIdOrderByStartedAtDesc(Long customerId);
}
interface EmailRepository extends JpaRepository<Email, Long> {
    List<Email> findByCustomerIdOrderBySentAtDesc(Long customerId);
}
interface OfferRepository extends JpaRepository<Offer, Long> {
    List<Offer> findByCustomerIdOrderByCreatedAtDesc(Long customerId);
}
interface OfferResponseRepository extends JpaRepository<OfferResponse, Long> {
    List<OfferResponse> findByCustomerIdOrderByCreatedAtDesc(Long customerId);
}
