package com.pulsecrm.interaction;

import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.mock.mockito.MockBean;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;
import static org.mockito.Mockito.when;

import java.time.Instant;
import java.util.List;

@SpringBootTest
@AutoConfigureMockMvc
class ComplaintControllerTest {
    @Autowired MockMvc mvc;
    @Autowired ObjectMapper mapper;
    @MockBean EventPublisher events;
    @MockBean RetentionTaskProjectionRepository retentionTasks;

    @Test
    void createsComplaintAndProvidesCustomerScopedSummary() throws Exception {
        mvc.perform(post("/api/customers/42/complaints")
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"text\":\"Problème non résolu\"}"))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.customerId").value(42));

        mvc.perform(get("/api/customers/42/complaints/summary"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.complaints30d").value(1))
                .andExpect(jsonPath("$.lastComment").value("Problème non résolu"));

        mvc.perform(get("/api/customers/43/complaints/summary"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.complaints30d").value(0))
                .andExpect(jsonPath("$.lastComment").value(""));
    }

    @Test
    void timelineCombinesInteractionsAndRetentionActionsInTimeOrder() throws Exception {
        when(retentionTasks.findByCustomerIdOrderByCreatedAtDesc(88L)).thenReturn(List.of(
                new RetentionTaskProjection(12L, 88L, "Client", "Agent", 91, 24,
                        "Contacter le client", "SUPPORT_CALL", "DONE",
                        Instant.parse("2026-01-02T10:00:00Z"),
                        Instant.parse("2026-01-03T10:00:00Z"), Instant.parse("2026-01-03T10:00:00Z"))));

        mvc.perform(post("/api/customers/88/complaints")
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"text\":\"Problème de réseau\"}"))
                .andExpect(status().isCreated());
        mvc.perform(post("/api/customers/88/calls")
                .contentType(MediaType.APPLICATION_JSON)
                .content("""
                        {"durationSeconds":180,"summary":"Échange avec le client","outcome":"ACCEPTED"}
                        """))
                .andExpect(status().isCreated());

        mvc.perform(get("/api/customers/88/timeline"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[0].type").value("CALL"))
                .andExpect(jsonPath("$[1].type").value("COMPLAINT"))
                .andExpect(jsonPath("$[2].type").value("RETENTION_TASK_COMPLETED"));
    }

    @Test
    void recordsEmailOfferAndAcceptedResponseInCustomerTimeline() throws Exception {
        when(retentionTasks.findByCustomerIdOrderByCreatedAtDesc(89L)).thenReturn(List.of());
        mvc.perform(post("/api/customers/89/emails")
                .contentType(MediaType.APPLICATION_JSON)
                .content("""
                        {"recipient":"client@example.com","subject":"Suivi","body":"Votre demande est traitée",
                         "outcome":"NO_RESPONSE"}
                        """))
                .andExpect(status().isCreated());

        String offerResponse = mvc.perform(post("/api/customers/89/offers")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"title":"Remise fidélité","description":"10 % pendant trois mois"}
                                """))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.status").value("PROPOSED"))
                .andReturn().getResponse().getContentAsString();
        long offerId = mapper.readTree(offerResponse).get("id").asLong();

        mvc.perform(post("/api/customers/89/offers/{offerId}/responses", offerId)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"response\":\"ACCEPTED\"}"))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.response").value("ACCEPTED"));

        mvc.perform(get("/api/customers/89/timeline"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[0].type").value("OFFER_RESPONSE"))
                .andExpect(jsonPath("$[0].outcome").value("ACCEPTED"))
                .andExpect(jsonPath("$[1].type").value("OFFER"))
                .andExpect(jsonPath("$[1].status").value("ACCEPTED"))
                .andExpect(jsonPath("$[2].type").value("EMAIL"))
                .andExpect(jsonPath("$[2].outcome").value("NO_RESPONSE"));
    }
}
