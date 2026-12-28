package com.pulsecrm.interaction;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.mock.mockito.MockBean;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;

import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.jwt;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.security.core.authority.AuthorityUtils.createAuthorityList;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest
@AutoConfigureMockMvc
class ComplaintAccessSecurityTest {
    @Autowired MockMvc mvc;
    @Autowired ComplaintRepository complaints;
    @MockBean EventPublisher events;

    @Test
    void adminComplaintsRequiresAdminRole() throws Exception {
        mvc.perform(get("/api/admin/complaints")).andExpect(status().isUnauthorized());
        mvc.perform(get("/api/admin/complaints").with(jwt().authorities(createAuthorityList("ROLE_CLIENT"))))
                .andExpect(status().isForbidden());
        mvc.perform(get("/api/admin/complaints").with(jwt().authorities(createAuthorityList("ROLE_ADMIN"))))
                .andExpect(status().isOk());
    }

    @Test
    void clientCannotReadAnotherCustomersComplaint() throws Exception {
        Complaint complaint = complaints.save(new Complaint(2L, "privé"));
        mvc.perform(get("/api/me/complaints/{id}", complaint.getId())
                        .with(jwt().jwt(token -> token.claim("customer_id", 1))))
                .andExpect(status().isNotFound());
    }

    @Test
    void complaintCustomerComesOnlyFromJwtClaim() throws Exception {
        mvc.perform(org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post("/api/me/complaints")
                        .with(jwt().jwt(token -> token.claim("customer_id", 1)))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"text\":\"ma demande\",\"customerId\":2}"))
                .andExpect(status().isCreated())
                .andExpect(org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath("$.customerId").value(1));
    }
}
