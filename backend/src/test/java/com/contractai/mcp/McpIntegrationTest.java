package com.contractai.mcp;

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

import java.util.Map;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
@Import(DeterministicEmbeddingTestConfig.class)
class McpIntegrationTest {

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private ObjectMapper objectMapper;

    @Test
    void mcpDiscoveryReusePermissionScopesAndTracing() throws Exception {
        String tokenA = register("mcpA@contractai.test", "MCP User A");
        String tokenB = register("mcpB@contractai.test", "MCP User B");

        // 1. Discover all tools
        MvcResult toolsRes = mockMvc.perform(get("/api/v1/mcp/tools")
                        .header("Authorization", "Bearer " + tokenA))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.success").value(true))
                .andReturn();
        JsonNode tools = objectMapper.readTree(toolsRes.getResponse().getContentAsString()).path("data");
        assertThat(tools.size()).isGreaterThanOrEqualTo(25);

        // 2. Permission boundary: POLICY agent cannot invoke RISK tool -> 403
        var forbiddenReq = new McpController.InvokeRequest(
                "calculate_risk_score", AgentRole.POLICY, Map.of("severity", 4, "likelihood", 3));
        mockMvc.perform(post("/api/v1/mcp/invoke")
                        .header("Authorization", "Bearer " + tokenA)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(forbiddenReq)))
                .andExpect(status().isForbidden());

        // 3. Deterministic risk calculation via RISK agent
        var riskReq = new McpController.InvokeRequest(
                "calculate_risk_score", AgentRole.RISK, Map.of("severity", 4, "likelihood", 3));
        mockMvc.perform(post("/api/v1/mcp/invoke")
                        .header("Authorization", "Bearer " + tokenA)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(riskReq)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.success").value(true))
                .andExpect(jsonPath("$.data.data.score").value(12))
                .andExpect(jsonPath("$.data.data.band").value("HIGH"));

        // 4. Upload a contract as User A and test shared RAG MCP tool reuse + User B isolation
        byte[] pdf = DocumentParserServiceTest.createSamplePdf(
                "SECTION 4. TERMINATION\nCompany may terminate without notice at its sole discretion."
        );
        MvcResult uploadRes = mockMvc.perform(multipart("/api/v1/documents")
                        .file(new MockMultipartFile("file", "nda.pdf", "application/pdf", pdf))
                        .param("title", "Vendor Agreement")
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

        // CONTRACT agent reuses search_contract_documents
        var searchReq = new McpController.InvokeRequest(
                "search_contract_documents", AgentRole.CONTRACT,
                Map.of("query", "terminate without notice", "documentId", docId.toString()));
        mockMvc.perform(post("/api/v1/mcp/invoke")
                        .header("Authorization", "Bearer " + tokenA)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(searchReq)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.success").value(true))
                .andExpect(jsonPath("$.data.citations[0].pageNumber").value(1));

        // User B cannot access User A's document via Document MCP
        var crossUserReq = new McpController.InvokeRequest(
                "get_document_details", AgentRole.SUPERVISOR, Map.of("documentId", docId.toString()));
        mockMvc.perform(post("/api/v1/mcp/invoke")
                        .header("Authorization", "Bearer " + tokenB)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(crossUserReq)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.success").value(false));

        // 5. Verify invocation traces recorded for User A
        mockMvc.perform(get("/api/v1/mcp/traces")
                        .header("Authorization", "Bearer " + tokenA))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.length()").value(2));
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
