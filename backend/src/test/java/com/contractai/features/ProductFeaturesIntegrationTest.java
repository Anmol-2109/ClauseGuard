package com.contractai.features;

import com.contractai.auth.dto.RegisterRequest;
import com.contractai.document.DocumentParserServiceTest;
import com.contractai.features.amendments.AmendmentController;
import com.contractai.features.chat.AssistantController;
import com.contractai.features.compare.ContractComparisonController;
import com.contractai.features.compliance.ComplianceController;
import com.contractai.features.reports.ReportController;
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
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
@Import(DeterministicEmbeddingTestConfig.class)
class ProductFeaturesIntegrationTest {

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private ObjectMapper objectMapper;

    @Test
    void fullConsumerWorkflowChatAnalyzeCompareComplianceAmendReportAndHistory() throws Exception {
        String tokenA = register("prodA@contractai.test", "Product User A");
        String tokenB = register("prodB@contractai.test", "Product User B");

        UUID doc1 = uploadAndWait(tokenA, "Contract V1",
                "SECTION 1. CONFIDENTIALITY\nKeep all proprietary information confidential.",
                "SECTION 5. TERMINATION\nCompany may terminate without notice at its sole discretion. Unlimited liability applies.");

        UUID doc2 = uploadAndWait(tokenA, "Contract V2",
                "SECTION 1. CONFIDENTIALITY\nKeep all proprietary information confidential.",
                "SECTION 5. TERMINATION\nEither party may terminate with 30 days written notice.",
                "SECTION 9. DATA PROTECTION\nBoth parties shall comply with applicable privacy laws.");

        // 1. Assistant Chat & Conversations
        var chatReq = new AssistantController.ChatRequest(null, doc1, "What does Section 5 say about termination?", "California");
        MvcResult chatRes = mockMvc.perform(post("/api/v1/assistant/chat")
                        .header("Authorization", "Bearer " + tokenA)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(chatReq)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.citations.length()").value(org.hamcrest.Matchers.greaterThanOrEqualTo(1)))
                .andReturn();
        String convId = objectMapper.readTree(chatRes.getResponse().getContentAsString())
                .path("data").path("conversationId").asText();

        mockMvc.perform(get("/api/v1/conversations/" + convId)
                        .header("Authorization", "Bearer " + tokenA))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.messages.length()").value(2));

        mockMvc.perform(get("/api/v1/conversations/" + convId)
                        .header("Authorization", "Bearer " + tokenB))
                .andExpect(status().isNotFound());

        // 2. Contract Analysis & Deterministic Risk Findings
        MvcResult analysisRes = mockMvc.perform(post("/api/v1/analysis/contract/" + doc1)
                        .param("jurisdiction", "California")
                        .header("Authorization", "Bearer " + tokenA))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.riskFindings.length()").value(org.hamcrest.Matchers.greaterThanOrEqualTo(1)))
                .andReturn();
        String analysisId = objectMapper.readTree(analysisRes.getResponse().getContentAsString())
                .path("data").path("analysis").path("id").asText();
        assertThat(analysisId).isNotBlank();

        // 3. Side-by-Side Contract Comparison
        var cmpReq = new ContractComparisonController.CompareRequest(doc1, doc2, null, null);
        mockMvc.perform(post("/api/v1/contracts/compare")
                        .header("Authorization", "Bearer " + tokenA)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(cmpReq)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.addedCount").value(1))
                .andExpect(jsonPath("$.data.modifiedCount").value(1))
                .andExpect(jsonPath("$.data.unchangedCount").value(1));

        // 4. Compliance Check
        var compReq = new ComplianceController.ComplianceCheckRequest(
                doc2, "California", List.of("Clear termination notice period", "Data protection safeguards"));
        mockMvc.perform(post("/api/v1/compliance/check")
                        .header("Authorization", "Bearer " + tokenA)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(compReq)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.jurisdiction").value("California"));

        // 5. Suggested Amendments with Human Approval
        var amendReq = new AmendmentController.SuggestRequest(doc1, "Unilateral termination without notice", null);
        MvcResult amendRes = mockMvc.perform(post("/api/v1/amendments/suggest")
                        .header("Authorization", "Bearer " + tokenA)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(amendReq)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.approvalStatus").value("PENDING"))
                .andReturn();
        String amendId = objectMapper.readTree(amendRes.getResponse().getContentAsString())
                .path("data").path("id").asText();

        var approveReq = new AmendmentController.ReviewRequest("Require 30 days mutual written notice.", "APPROVED");
        mockMvc.perform(patch("/api/v1/amendments/" + amendId)
                        .header("Authorization", "Bearer " + tokenA)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(approveReq)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.approvalStatus").value("APPROVED"));

        // 6. Reports & Download + Unified History
        var repReq = new ReportController.CreateReportRequest(doc1, "FULL");
        MvcResult repRes = mockMvc.perform(post("/api/v1/reports")
                        .header("Authorization", "Bearer " + tokenA)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(repReq)))
                .andExpect(status().isOk())
                .andReturn();
        String reportId = objectMapper.readTree(repRes.getResponse().getContentAsString())
                .path("data").path("id").asText();

        mockMvc.perform(get("/api/v1/reports/" + reportId + "/download")
                        .header("Authorization", "Bearer " + tokenA))
                .andExpect(status().isOk())
                .andExpect(content().string(org.hamcrest.Matchers.containsString("Contract Intelligence Report")));

        mockMvc.perform(get("/api/v1/history")
                        .header("Authorization", "Bearer " + tokenA))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.analyses.length()").value(1))
                .andExpect(jsonPath("$.data.reports.length()").value(1));
    }

    private UUID uploadAndWait(String token, String title, String... pages) throws Exception {
        byte[] pdf = DocumentParserServiceTest.createSamplePdf(pages);
        MvcResult uploadRes = mockMvc.perform(multipart("/api/v1/documents")
                        .file(new MockMultipartFile("file", title + ".pdf", "application/pdf", pdf))
                        .param("title", title)
                        .header("Authorization", "Bearer " + token))
                .andExpect(status().isCreated())
                .andReturn();
        UUID docId = UUID.fromString(objectMapper.readTree(uploadRes.getResponse().getContentAsString())
                .path("data").path("id").asText());

        for (int i = 0; i < 60; i++) {
            MvcResult st = mockMvc.perform(get("/api/v1/documents/" + docId + "/status")
                            .header("Authorization", "Bearer " + token)).andReturn();
            JsonNode data = objectMapper.readTree(st.getResponse().getContentAsString()).path("data");
            String s = data.path("status").asText();
            if ("COMPLETED".equals(s) || "FAILED".equals(s)) break;
            Thread.sleep(100);
        }
        return docId;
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
