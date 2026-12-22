package com.pulsecrm.retention;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.mock.mockito.MockBean;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;
import com.fasterxml.jackson.databind.ObjectMapper;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.verify;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest
@AutoConfigureMockMvc
class RetentionTaskControllerTest {
    @Autowired MockMvc mvc;
    @Autowired ObjectMapper mapper;
    @Autowired RetentionTaskService tasks;
    @MockBean EventPublisher events;

    @Test
    void includesClaimTypeAndRecommendedOfferInTaskMessage() {
        RetentionTask task = tasks.createFromPrediction(new DomainEvent(
                java.util.UUID.randomUUID(),
                "CHURN_SCORE_UPDATED",
                java.time.Instant.now(),
                java.util.Map.of(
                        "customerId", 77,
                        "customerName", "Client",
                        "score", 91,
                        "claimType", "FACTURATION",
                        "isNegative", true,
                        "recommendedOffer", "Faire vérifier la facture en priorité.",
                        "reasons", java.util.List.of("Type de réclamation : FACTURATION",
                                "sentiment négatif"))));

        assertTrue(task.getMessage().contains("Type de réclamation : FACTURATION"));
        assertTrue(task.getMessage().contains("Offre recommandée : Faire vérifier la facture en priorité."));
    }

    @Test
    void createsOnlyOneActiveTaskAndTracksItsLifecycle() throws Exception {
        String request = """
                {"customerId":42,"customerName":"Test Client","agentName":"Agent Test",
                 "agentEmail":"agent@example.com","score":92,"message":"Risque élevé",
                 "strategy":"SUPPORT_CALL"}
                """;

        String firstResponse = mvc.perform(post("/api/tasks")
                        .contentType(MediaType.APPLICATION_JSON).content(request))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.status").value("OPEN"))
                .andExpect(jsonPath("$.strategy").value("SUPPORT_CALL"))
                .andExpect(jsonPath("$.score").value(92))
                .andReturn().getResponse().getContentAsString();
        String taskId = mapper.readTree(firstResponse).get("id").asText();
        mvc.perform(post("/api/tasks").contentType(MediaType.APPLICATION_JSON).content(request))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.id").value(taskId));

        mvc.perform(patch("/api/tasks/{id}", taskId).contentType(MediaType.APPLICATION_JSON)
                .content("{\"status\":\"IN_PROGRESS\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("IN_PROGRESS"));
        mvc.perform(patch("/api/tasks/{id}", taskId).contentType(MediaType.APPLICATION_JSON)
                .content("{\"status\":\"DONE\",\"scoreAfter\":28}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("DONE"))
                .andExpect(jsonPath("$.scoreAfter").value(28))
                .andExpect(jsonPath("$.completedAt").isNotEmpty());

        verify(events, org.mockito.Mockito.atLeastOnce())
                .publish(any(), any(), any(), any());
    }

    @Test
    void rejectsSkippingTaskLifecycle() throws Exception {
        String response = mvc.perform(post("/api/tasks").contentType(MediaType.APPLICATION_JSON)
                .content("""
                        {"customerId":43,"customerName":"Another Client","score":85,"message":"Risque",
                         "strategy":"COMMERCIAL_OFFER"}
                        """))
                .andExpect(status().isCreated())
                .andReturn().getResponse().getContentAsString();
        String taskId = mapper.readTree(response).get("id").asText();

        mvc.perform(patch("/api/tasks/{id}", taskId).contentType(MediaType.APPLICATION_JSON)
                .content("{\"status\":\"DONE\"}"))
                .andExpect(status().isConflict());
        mvc.perform(patch("/api/tasks/{id}", taskId).contentType(MediaType.APPLICATION_JSON)
                .content("{\"status\":\"IN_PROGRESS\"}"))
                .andExpect(status().isOk());
        mvc.perform(patch("/api/tasks/{id}", taskId).contentType(MediaType.APPLICATION_JSON)
                .content("{\"status\":\"DONE\"}"))
                .andExpect(status().isBadRequest());
    }
}
