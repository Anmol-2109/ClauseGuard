package com.contractai.agents;

import com.contractai.auth.dto.RegisterRequest;
import com.contractai.document.DocumentParserServiceTest;
import com.contractai.rag.DeterministicEmbeddingTestConfig;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;
import org.springframework.http.MediaType;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;

import java.util.List;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
@Import(DeterministicEmbeddingTestConfig.class)
class AgentOrchestrationIntegrationTest {

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private ObjectMapper objectMapper;

    @Test
    void simpleQaAndFullMultiAgentReviewWithIsolation() throws Exception {
        String tokenA = register("agentA@contractai.test", "Agent User A");
        String tokenB = register("agentB@contractai.test", "Agent User B");

        byte[] pdf = DocumentParserServiceTest.createSamplePdf(
                "SECTION 1. CONFIDENTIALITY\nReceiving party shall protect all confidential information.",
                "SECTION 5. TERMINATION\nCompany may terminate without notice at its sole discretion. Unlimited liability applies."
        );
        MvcResult uploadRes = mockMvc.perform(multipart("/api/v1/documents")
                        .file(new MockMultipartFile("file", "service.pdf", "application/pdf", pdf))
                        .param("title", "Service Contract")
                        .header("Authorization", "Bearer " + tokenA))
                .andExpect(status().isCreated())
                .andReturn();
        UUID docId = UUID.fromString(objectMapper.readTree(uploadRes.getResponse().getContentAsString())
                .path("data").path("id").asText());

        for (int i = 0; i < 60; i++) {
            MvcResult st = mockMvc.perform(get("/api/v1/documents/" + docId + "/status")
                            .header("Authorization", "Bearer " + tokenA)).andReturn();
            String s = objectMapper.readTree(st.getResponse().getContentAsString()).path("data").path("status").asText();
            if ("COMPLETED".equals(s) || "FAILED".equals(s)) break;
            Thread.sleep(100);
        }

        // 1. Simple QA should only run CONTRACT agent
        var simpleReq = new AgentOrchestrationController.ExecuteWorkflowRequest(
                "What does Section 5 say about termination?", docId, null, "California", null, null);
        MvcResult simpleRes = mockMvc.perform(post("/api/v1/agents/execute")
                        .header("Authorization", "Bearer " + tokenA)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(simpleReq)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.taskType").value("SIMPLE_QA"))
                .andExpect(jsonPath("$.data.status").value("COMPLETED"))
                .andReturn();

        JsonNode simpleData = objectMapper.readTree(simpleRes.getResponse().getContentAsString()).path("data");
        assertThat(simpleData.path("agentResults").size()).isEqualTo(1);
        assertThat(simpleData.path("citations").size()).isGreaterThanOrEqualTo(1);

        // 2. Full Review should run all 6 specialist agents across parallel/sequential stages
        var fullReq = new AgentOrchestrationController.ExecuteWorkflowRequest(
                "Full review: identify risks, check compliance, and suggest improvements",
                docId, null, "California",
                List.of("Clear termination notice period", "Reasonable limitation of liability cap"),
                null);
        MvcResult fullRes = mockMvc.perform(post("/api/v1/agents/execute")
                        .header("Authorization", "Bearer " + tokenA)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(fullReq)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.taskType").value("FULL_REVIEW"))
                .andExpect(jsonPath("$.data.status").value("COMPLETED"))
                .andReturn();

        JsonNode fullData = objectMapper.readTree(fullRes.getResponse().getContentAsString()).path("data");
        assertThat(fullData.path("agentResults").size()).isEqualTo(6);
        String executionId = fullData.path("executionId").asText();

        // 3. Execution details available to User A, hidden (404) from User B
        mockMvc.perform(get("/api/v1/agents/executions/" + executionId)
                        .header("Authorization", "Bearer " + tokenA))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.tasks.length()").value(6));

        mockMvc.perform(get("/api/v1/agents/executions/" + executionId)
                        .header("Authorization", "Bearer " + tokenB))
                .andExpect(status().isNotFound());
    }

    private String register(String email, String name) throws Exception {
        var req = new RegisterRequest(email, "StrongPass123!", name, "California");
        MvcResult res = mockMvc.perform(post("/api/v1/auth/register")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(req)))
                .andExpect(status().isCreated())
                .andReturn();
        return objectMapper.readTree(res.getResponse().getContentAsString())
                .path("data").path("accessToken").asText();
    }
}
