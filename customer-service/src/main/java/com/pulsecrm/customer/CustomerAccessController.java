package com.pulsecrm.customer;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;

import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpStatus;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.client.RestClient;
import org.springframework.web.server.ResponseStatusException;

@RestController
@RequestMapping("/api")
public class CustomerAccessController {
    public record Profile(String name, String phone, String address) {}
    public record ProfileUpdate(@NotBlank String name, String phone, String address) {}

    private final CustomerRepository customers;
    private final CustomerCache cache;
    private final RestClient interactionClient;
    private final RestClient predictionClient;
    private final int alertThreshold;

    public CustomerAccessController(
            CustomerRepository customers,
            CustomerCache cache,
            RestClient.Builder restClientBuilder,
            @Value("${pulsecrm.interaction-url:http://localhost:8081}") String interactionUrl,
            @Value("${pulsecrm.prediction-url:http://localhost:8000}") String predictionUrl,
            @Value("${ALERT_THRESHOLD:80}") int alertThreshold) {
        this.customers = customers;
        this.cache = cache;
        this.interactionClient = restClientBuilder.baseUrl(interactionUrl).build();
        this.predictionClient = restClientBuilder.baseUrl(predictionUrl).build();
        this.alertThreshold = alertThreshold;
    }

    @GetMapping("/me/profile")
    public Profile myProfile(@AuthenticationPrincipal Jwt jwt) {
        long customerId = customerId(jwt);
        CustomerCache.ProfileData profile = cache.getOrLoadProfile(customerId, () ->
                CustomerCache.profileOf(findCustomer(customerId)));
        return new Profile(profile.name(), profile.phone(), profile.address());
    }

    @PutMapping("/me/profile")
    public Profile updateMyProfile(@AuthenticationPrincipal Jwt jwt, @Valid @RequestBody ProfileUpdate update) {
        Customer customer = findOwnedCustomer(jwt);
        customer.setName(update.name());
        customer.setPhone(update.phone());
        customer.setAddress(update.address());
        Customer saved = customers.save(customer);
        cache.evictProfile(saved.getId());
        return toProfile(saved);
    }

    @GetMapping("/admin/customers")
    public List<Customer> allCustomers() {
        return customers.findAll().stream().map(customer -> {
            long customerId = customer.getId();
            CustomerCache.ProfileData profile = cache.getOrLoadProfile(customerId,
                    () -> CustomerCache.profileOf(customer));
            CustomerCache.ScoreData score = cache.getOrLoadScore(customerId,
                    () -> CustomerCache.scoreOf(customer));
            customer.setName(profile.name());
            customer.setPhone(profile.phone());
            customer.setAddress(profile.address());
            customer.setChurnScore(score.churnScore());
            customer.setRiskLevel(score.riskLevel());
            customer.setSentimentLabel(score.sentimentLabel());
            customer.setSentimentScore(score.sentimentScore());
            customer.setSentimentConfidence(score.sentimentConfidence());
            return customer;
        }).toList();
    }

    @GetMapping("/admin/customers/{id}/score")
    public CustomerCache.ScoreData customerScore(@PathVariable Long id) {
        return cache.getOrLoadScore(id, () -> CustomerCache.scoreOf(findCustomer(id)));
    }

    @GetMapping("/admin/stats")
    public Map<String, Object> stats() {
        List<Customer> all = customers.findAll();
        Map<Long, CustomerCache.ScoreData> scoresByCustomer = new LinkedHashMap<>();
        for (Customer customer : all) {
            long customerId = customer.getId();
            scoresByCustomer.put(customerId, cache.getOrLoadScore(customerId,
                    () -> CustomerCache.scoreOf(customer)));
        }
        List<CustomerCache.ScoreData> scores = List.copyOf(scoresByCustomer.values());
        Map<String, Long> risks = Map.of(
                "LOW", scores.stream().filter(score -> "LOW".equals(score.riskLevel())).count(),
                "MEDIUM", scores.stream().filter(score -> "MEDIUM".equals(score.riskLevel())).count(),
                "HIGH", scores.stream().filter(score -> "HIGH".equals(score.riskLevel())).count());
        Map<String, Long> sentiments = Map.of(
                "positive", scores.stream().filter(score -> "positive".equalsIgnoreCase(score.sentimentLabel())).count(),
                "negative", scores.stream().filter(score -> "negative".equalsIgnoreCase(score.sentimentLabel())).count(),
                "neutral", scores.stream().filter(score -> "neutral".equalsIgnoreCase(score.sentimentLabel())).count());
        Object complaintStats = interactionClient.get()
                .uri("/api/internal/complaints/stats")
                .retrieve()
                .body(Map.class);
        Map<String, Object> result = new LinkedHashMap<>();
        result.put("totalCustomers", all.size());
        result.put("riskDistribution", risks);
        result.put("sentiments", sentiments);
        result.put("sentimentsByClient", all.stream().map(c -> Map.of(
                "customerId", c.getId(),
                "name", c.getName(),
                "sentiment", Objects.toString(scoresByCustomer.get(c.getId()).sentimentLabel(), "neutral"),
                "score", scoresByCustomer.get(c.getId()).sentimentScore() == null
                        ? 0.0 : scoresByCustomer.get(c.getId()).sentimentScore())).toList());
        result.put("complaintsByStatus", complaintStats);
        return result;
    }

    @GetMapping("/admin/model-info")
    public Map<String, Object> modelInfo() {
        Map<String, Object> result = new LinkedHashMap<>();
        Map<?, ?> predictionInfo = predictionClient.get().uri("/model-info").retrieve().body(Map.class);
        if (predictionInfo == null) {
            throw new IllegalStateException("Prediction service returned an empty model description");
        }
        predictionInfo.forEach((key, value) -> result.put(String.valueOf(key), value));
        result.put("sentimentModel", "TF-IDF + régression logistique");
        result.put("alertThreshold", alertThreshold);
        return result;
    }

    private Customer findOwnedCustomer(Jwt jwt) {
        return findCustomer(customerId(jwt));
    }

    private long customerId(Jwt jwt) {
        Object customerId = jwt.getClaim("customer_id");
        if (!(customerId instanceof Number id)) {
            throw new ResponseStatusException(HttpStatus.FORBIDDEN, "Missing customer_id claim");
        }
        return id.longValue();
    }

    private Customer findCustomer(long customerId) {
        return customers.findById(customerId)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND));
    }

    private Profile toProfile(Customer customer) {
        return new Profile(customer.getName(), customer.getPhone(), customer.getAddress());
    }
}
