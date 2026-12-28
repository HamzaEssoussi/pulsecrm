package com.pulsecrm.retention;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.web.servlet.MockMvc;

import static org.springframework.security.core.authority.AuthorityUtils.createAuthorityList;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.jwt;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest
@AutoConfigureMockMvc
class RetentionSecurityTest {
    @Autowired MockMvc mvc;

    @Test
    void adminTasksRequiresAdminRole() throws Exception {
        mvc.perform(get("/api/admin/tasks")).andExpect(status().isUnauthorized());
        mvc.perform(get("/api/admin/tasks").with(jwt().authorities(createAuthorityList("ROLE_CLIENT"))))
                .andExpect(status().isForbidden());
        mvc.perform(get("/api/admin/tasks").with(jwt().authorities(createAuthorityList("ROLE_ADMIN"))))
                .andExpect(status().isOk());
    }
}
