package com.pulsecrm.customer;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.mock.mockito.MockBean;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;

import static org.springframework.security.core.authority.AuthorityUtils.createAuthorityList;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.jwt;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest(properties = {"REDIS_HOST=127.0.0.1", "REDIS_PORT=1"})
@AutoConfigureMockMvc
class CustomerSecurityTest {
    @Autowired MockMvc mvc;
    @Autowired CustomerRepository customers;
    @MockBean CustomerPredictionPublisher predictions;

    @Test
    void adminCustomersRequiresAdminRole() throws Exception {
        mvc.perform(get("/api/admin/customers")).andExpect(status().isUnauthorized());
        mvc.perform(get("/api/admin/customers").with(jwt().authorities(createAuthorityList("ROLE_CLIENT"))))
                .andExpect(status().isForbidden());
        mvc.perform(get("/api/admin/customers").with(jwt().authorities(createAuthorityList("ROLE_ADMIN"))))
                .andExpect(status().isOk());
    }

    @Test
    void profileStillLoadsFromDatabaseWhenRedisIsUnavailable() throws Exception {
        Customer customer = customers.save(new Customer("Cache fallback", "fallback@example.com",
                "Standard", 0, 0, 0));
        mvc.perform(get("/api/me/profile")
                        .with(jwt().authorities(createAuthorityList("ROLE_CLIENT"))
                                .jwt(token -> token.claim("customer_id", customer.getId()))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.name").value("Cache fallback"));
        mvc.perform(put("/api/me/profile")
                        .with(jwt().authorities(createAuthorityList("ROLE_CLIENT"))
                                .jwt(token -> token.claim("customer_id", customer.getId())))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"name\":\"Updated profile\",\"phone\":\"555\",\"address\":\"New address\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.name").value("Updated profile"));
        mvc.perform(get("/api/me/profile")
                        .with(jwt().authorities(createAuthorityList("ROLE_CLIENT"))
                                .jwt(token -> token.claim("customer_id", customer.getId()))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.name").value("Updated profile"));
    }
}
