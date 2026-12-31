package com.contractai.admin;

import com.contractai.auth.dto.LoginRequest;
import com.contractai.auth.dto.RegisterRequest;
import com.contractai.rag.DeterministicEmbeddingTestConfig;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;
import org.springframework.http.MediaType;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
@Import(DeterministicEmbeddingTestConfig.class)
class AdminObservabilitySecurityTest {

    @Autowired private MockMvc mockMvc;
    @Autowired private ObjectMapper objectMapper;

    @Test
    void enforcesAdminOnlyObservabilityAndUserManagement() throws Exception {
        // 1. Register a regular USER and verify 403 Forbidden on admin & observability endpoints
        var userReg = new RegisterRequest("regular-obs@contractai.test", "StrongPass!123", "Regular User", "US-CA");
        MvcResult userRegRes = mockMvc.perform(post("/api/v1/auth/register")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(userReg)))
                .andExpect(status().isCreated())
                .andExpect(header().exists("X-Request-Id"))
                .andReturn();
        String userToken = objectMapper.readTree(userRegRes.getResponse().getContentAsString())
                .path("data").path("accessToken").asText();

        mockMvc.perform(get("/api/v1/admin/observability/overview")
                        .header("Authorization", "Bearer " + userToken))
                .andExpect(status().isForbidden());

        mockMvc.perform(get("/api/v1/admin/users")
                        .header("Authorization", "Bearer " + userToken))
                .andExpect(status().isForbidden());

        mockMvc.perform(get("/actuator/prometheus")
                        .header("Authorization", "Bearer " + userToken))
                .andExpect(status().isForbidden());

        mockMvc.perform(post("/api/v1/rag/evaluate/cuad-sample?documentId=00000000-0000-0000-0000-000000000001")
                        .header("Authorization", "Bearer " + userToken))
                .andExpect(status().isForbidden());

        // 2. Log in as bootstrapped ADMIN and verify full observability & governance access
        var adminLogin = new LoginRequest("admin@contractai.local", "AdminPass!123");
        MvcResult adminLoginRes = mockMvc.perform(post("/api/v1/auth/login")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(adminLogin)))
                .andExpect(status().isOk())
                .andReturn();
        JsonNode adminData = objectMapper.readTree(adminLoginRes.getResponse().getContentAsString()).path("data");
        String adminToken = adminData.path("accessToken").asText();
        String adminId = adminData.path("user").path("userId").asText();
        assertThat(adminData.path("user").path("role").asText()).isEqualTo("ADMIN");

        MvcResult ovRes = mockMvc.perform(get("/api/v1/admin/observability/overview")
                        .header("Authorization", "Bearer " + adminToken)
                        .header("X-Request-Id", "trace-test-123"))
                .andExpect(status().isOk())
                .andExpect(header().string("X-Request-Id", "trace-test-123"))
                .andReturn();
        JsonNode ovJson = objectMapper.readTree(ovRes.getResponse().getContentAsString()).path("data");
        assertThat(ovJson.path("totalUsers").asLong()).isGreaterThanOrEqualTo(2);
        assertThat(ovJson.path("dependencies").isArray()).isTrue();

        // 3. Admin cannot self-demote or self-disable
        mockMvc.perform(patch("/api/v1/admin/users/" + adminId + "/role")
                        .header("Authorization", "Bearer " + adminToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"role\":\"USER\"}"))
                .andExpect(status().isBadRequest());

        mockMvc.perform(patch("/api/v1/admin/users/" + adminId + "/status")
                        .header("Authorization", "Bearer " + adminToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"enabled\":false}"))
                .andExpect(status().isBadRequest());

        // 4. Admin can list users, reset quota, and requeue DLQ
        MvcResult usersRes = mockMvc.perform(get("/api/v1/admin/users")
                        .header("Authorization", "Bearer " + adminToken))
                .andExpect(status().isOk())
                .andReturn();
        JsonNode usersArr = objectMapper.readTree(usersRes.getResponse().getContentAsString()).path("data");
        String targetUserId = null;
        for (JsonNode u : usersArr) {
            if ("regular-obs@contractai.test".equals(u.path("email").asText())) {
                targetUserId = u.path("id").asText();
                break;
            }
        }
        assertThat(targetUserId).isNotBlank();

        mockMvc.perform(post("/api/v1/admin/users/" + targetUserId + "/quota/reset")
                        .header("Authorization", "Bearer " + adminToken))
                .andExpect(status().isOk());

        mockMvc.perform(post("/api/v1/admin/observability/dlq/requeue")
                        .header("Authorization", "Bearer " + adminToken))
                .andExpect(status().isOk());

        // 5. Single-ADMIN invariant: promoting a second user to ADMIN is rejected with 400
        mockMvc.perform(patch("/api/v1/admin/users/" + targetUserId + "/role")
                        .header("Authorization", "Bearer " + adminToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"role\":\"ADMIN\"}"))
                .andExpect(status().isBadRequest());
    }
}
