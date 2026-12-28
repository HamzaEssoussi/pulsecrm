package com.pulsecrm.customer;

import java.math.BigDecimal;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.util.LinkedMultiValueMap;
import org.springframework.util.MultiValueMap;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientException;
import org.springframework.web.server.ResponseStatusException;

/**
 * Inscription automatique : crée la fiche client d'un compte Keycloak tout juste créé,
 * lui donne le rôle CLIENT et écrit l'attribut customer_id. Idempotent.
 * Développement : utilise le compte admin Keycloak (KEYCLOAK_ADMIN / KEYCLOAK_ADMIN_PASSWORD).
 */
@RestController
@RequestMapping("/api")
public class OnboardingController {
    private final CustomerRepository customers;
    private final CustomerPredictionPublisher predictions;
    private final RestClient keycloak;
    private final String realm;
    private final String adminUser;
    private final String adminPassword;

    public OnboardingController(CustomerRepository customers, CustomerPredictionPublisher predictions,
            RestClient.Builder builder,
            @Value("${KEYCLOAK_URL:http://keycloak:8080}") String keycloakUrl,
            @Value("${KEYCLOAK_REALM:pulsecrm}") String realm,
            @Value("${KEYCLOAK_ADMIN:admin}") String adminUser,
            @Value("${KEYCLOAK_ADMIN_PASSWORD:pulsecrm-dev}") String adminPassword) {
        this.customers = customers;
        this.predictions = predictions;
        this.keycloak = builder.baseUrl(keycloakUrl).build();
        this.realm = realm;
        this.adminUser = adminUser;
        this.adminPassword = adminPassword;
    }

    @PostMapping("/onboard")
    @SuppressWarnings("unchecked")
    public Map<String, Object> onboard(@AuthenticationPrincipal Jwt jwt) {
        if (jwt.getClaim("realm_access") instanceof Map<?, ?> access
                && access.get("roles") instanceof List<?> roles && roles.contains("ADMIN")) {
            throw new ResponseStatusException(HttpStatus.FORBIDDEN, "Réservé aux comptes clients");
        }
        if (jwt.getClaim("customer_id") instanceof Number id) {
            return Map.of("customerId", id.longValue());
        }
        Customer created = null;
        try {
            String bearer = "Bearer " + adminToken();
            Map<String, Object> user = keycloak.get().uri("/admin/realms/{r}/users/{id}", realm, jwt.getSubject())
                    .header(HttpHeaders.AUTHORIZATION, bearer).retrieve().body(Map.class);
            Map<String, Object> attributes = new HashMap<>();
            if (user.get("attributes") instanceof Map<?, ?> existing) {
                existing.forEach((k, v) -> attributes.put(String.valueOf(k), v));
            }
            if (attributes.get("customer_id") instanceof List<?> ids && !ids.isEmpty()) {
                assignClientRole(jwt.getSubject(), bearer);
                return Map.of("customerId", Long.parseLong(String.valueOf(ids.get(0))));
            }
            Customer customer = new Customer(displayName(jwt), jwt.getClaimAsString("email"), "Standard", 0, 0, 0);
            customer.setTenureMonths(0);
            customer.setMonthlyCharges(BigDecimal.ZERO);
            customer.setContractType("Month-to-month");
            customer.setAgentName("Agent PulseCRM");
            customer.setAgentEmail("agent@pulsecrm.local");
            created = customers.save(customer);
            attributes.put("customer_id", List.of(String.valueOf(created.getId())));
            user.put("attributes", attributes);
            keycloak.put().uri("/admin/realms/{r}/users/{id}", realm, jwt.getSubject())
                    .header(HttpHeaders.AUTHORIZATION, bearer).contentType(MediaType.APPLICATION_JSON)
                    .body(user).retrieve().toBodilessEntity();
            assignClientRole(jwt.getSubject(), bearer);
            try {
                predictions.customerCreated(created);
            } catch (RuntimeException ignored) {
                // le score initial sera calculé à la première réclamation
            }
            return Map.of("customerId", created.getId());
        } catch (RestClientException e) {
            if (created != null) customers.deleteById(created.getId());
            throw new ResponseStatusException(HttpStatus.SERVICE_UNAVAILABLE, "Keycloak indisponible", e);
        }
    }

    private String displayName(Jwt jwt) {
        String name = jwt.getClaimAsString("name");
        if (name == null || name.isBlank()) name = jwt.getClaimAsString("preferred_username");
        return name == null || name.isBlank() ? "Nouveau client" : name;
    }

    @SuppressWarnings("unchecked")
    private String adminToken() {
        MultiValueMap<String, String> form = new LinkedMultiValueMap<>();
        form.add("grant_type", "password");
        form.add("client_id", "admin-cli");
        form.add("username", adminUser);
        form.add("password", adminPassword);
        Map<String, Object> token = keycloak.post().uri("/realms/master/protocol/openid-connect/token")
                .contentType(MediaType.APPLICATION_FORM_URLENCODED).body(form).retrieve().body(Map.class);
        return String.valueOf(token.get("access_token"));
    }

    @SuppressWarnings("unchecked")
    private void assignClientRole(String userId, String bearer) {
        Map<String, Object> role = keycloak.get().uri("/admin/realms/{r}/roles/CLIENT", realm)
                .header(HttpHeaders.AUTHORIZATION, bearer).retrieve().body(Map.class);
        keycloak.post().uri("/admin/realms/{r}/users/{id}/role-mappings/realm", realm, userId)
                .header(HttpHeaders.AUTHORIZATION, bearer).contentType(MediaType.APPLICATION_JSON)
                .body(List.of(role)).retrieve().toBodilessEntity();
    }
}
