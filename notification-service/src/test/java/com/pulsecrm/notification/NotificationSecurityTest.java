package com.pulsecrm.notification;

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
class NotificationSecurityTest {
    @Autowired MockMvc mvc;

    @Test
    void adminNotificationsRequiresAdminRole() throws Exception {
        mvc.perform(get("/api/admin/notifications")).andExpect(status().isUnauthorized());
        mvc.perform(get("/api/admin/notifications").with(jwt().authorities(createAuthorityList("ROLE_CLIENT"))))
                .andExpect(status().isForbidden());
        mvc.perform(get("/api/admin/notifications").with(jwt().authorities(createAuthorityList("ROLE_ADMIN"))))
                .andExpect(status().isOk());
    }
}
