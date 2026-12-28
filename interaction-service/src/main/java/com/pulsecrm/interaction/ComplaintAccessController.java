package com.pulsecrm.interaction;

import java.util.List;
import java.util.Map;

import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import org.springframework.http.HttpStatus;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.server.ResponseStatusException;

@RestController
@RequestMapping("/api")
public class ComplaintAccessController {
    public record StatusUpdate(@NotBlank String status) {}

    private static final List<String> STATUSES = List.of("NOUVELLE", "EN_COURS", "RESOLUE", "REJETEE");
    private final ComplaintRepository complaints;
    private final ComplaintController complaintController;

    public ComplaintAccessController(ComplaintRepository complaints, ComplaintController complaintController) {
        this.complaints = complaints;
        this.complaintController = complaintController;
    }

    @PostMapping("/me/complaints")
    @ResponseStatus(HttpStatus.CREATED)
    public Complaint createMine(@AuthenticationPrincipal Jwt jwt,
                                @Valid @RequestBody ComplaintController.ComplaintRequest request) {
        return complaintController.createForCustomer(customerId(jwt), request);
    }

    @GetMapping("/me/complaints")
    public List<Complaint> myComplaints(@AuthenticationPrincipal Jwt jwt) {
        return complaints.findByCustomerIdOrderByCreatedAtDesc(customerId(jwt));
    }

    @GetMapping("/me/complaints/{id}")
    public Complaint myComplaint(@AuthenticationPrincipal Jwt jwt, @PathVariable Long id) {
        return complaints.findByIdAndCustomerId(id, customerId(jwt))
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND));
    }

    @GetMapping("/admin/complaints")
    public List<Complaint> allComplaints() {
        return complaints.findAllByOrderByCreatedAtDesc();
    }

    @PutMapping("/admin/complaints/{id}/status")
    public Complaint updateStatus(@PathVariable Long id, @Valid @RequestBody StatusUpdate update) {
        if (!STATUSES.contains(update.status())) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Invalid complaint status");
        }
        Complaint complaint = complaints.findById(id)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND));
        complaint.setStatus(update.status());
        return complaints.save(complaint);
    }

    @GetMapping("/internal/complaints/stats")
    public Map<String, Long> complaintStats() {
        return Map.of(
                "NOUVELLE", complaints.countByStatus("NOUVELLE"),
                "EN_COURS", complaints.countByStatus("EN_COURS"),
                "RESOLUE", complaints.countByStatus("RESOLUE"),
                "REJETEE", complaints.countByStatus("REJETEE"));
    }

    private long customerId(Jwt jwt) {
        Object value = jwt.getClaim("customer_id");
        if (!(value instanceof Number id)) {
            throw new ResponseStatusException(HttpStatus.FORBIDDEN, "Missing customer_id claim");
        }
        return id.longValue();
    }
}
