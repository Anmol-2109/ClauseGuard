package com.contractai.document;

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
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
@Import(DeterministicEmbeddingTestConfig.class)
class DocumentIntegrationTest {

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private ObjectMapper objectMapper;

    @Test
    void uploadIngestVersionIsolateAndDeleteDocument() throws Exception {
        String tokenA = registerAndGetToken("ownerA@contractai.test", "Owner A");
        String tokenB = registerAndGetToken("otherB@contractai.test", "Other B");

        byte[] pdfV1 = DocumentParserServiceTest.createSamplePdf(
                "EMPLOYMENT AGREEMENT\nEffective as of March 1, 2026 between Acme Corp and Bob Smith.\nGoverned by the laws of California.",
                "Termination: Either party may terminate upon 30 days notice. Limitation of liability applies."
        );

        MockMultipartFile fileV1 = new MockMultipartFile(
                "file", "employment-v1.pdf", "application/pdf", pdfV1
        );

        MvcResult uploadRes = mockMvc.perform(multipart("/api/v1/documents")
                        .file(fileV1)
                        .param("title", "Acme Employment Contract")
                        .param("documentType", "CONTRACT")
                        .header("Authorization", "Bearer " + tokenA))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.success").value(true))
                .andExpect(jsonPath("$.data.title").value("Acme Employment Contract"))
                .andReturn();

        String docId = objectMapper.readTree(uploadRes.getResponse().getContentAsString())
                .path("data").path("id").asText();

        // Poll status until async ingestion completes
        String statusValue = "";
        for (int i = 0; i < 100; i++) {
            MvcResult statusRes = mockMvc.perform(get("/api/v1/documents/" + docId + "/status")
                            .header("Authorization", "Bearer " + tokenA))
                    .andExpect(status().isOk())
                    .andReturn();
            JsonNode statusNode = objectMapper.readTree(statusRes.getResponse().getContentAsString()).path("data");
            statusValue = statusNode.path("status").asText();
            if ("COMPLETED".equals(statusValue) || "FAILED".equals(statusValue)) {
                break;
            }
            Thread.sleep(100);
        }
        assertThat(statusValue).isEqualTo("COMPLETED");

        // Verify metadata and pages
        mockMvc.perform(get("/api/v1/documents/" + docId)
                        .header("Authorization", "Bearer " + tokenA))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.searchable").value(true))
                .andExpect(jsonPath("$.data.metadata.agreementType").value("Employment Agreement"))
                .andExpect(jsonPath("$.data.metadata.governingJurisdiction").value("California"))
                .andExpect(jsonPath("$.data.pages.length()").value(2));

        // Verify User B cannot access User A's document
        mockMvc.perform(get("/api/v1/documents/" + docId)
                        .header("Authorization", "Bearer " + tokenB))
                .andExpect(status().isNotFound());

        // Duplicate checksum on same document should be rejected
        mockMvc.perform(multipart("/api/v1/documents/" + docId + "/versions")
                        .file(fileV1)
                        .header("Authorization", "Bearer " + tokenA))
                .andExpect(status().isBadRequest());

        // Upload revised v2
        byte[] pdfV2 = DocumentParserServiceTest.createSamplePdf(
                "EMPLOYMENT AGREEMENT (REVISED)\nEffective as of April 1, 2026 between Acme Corp and Bob Smith."
        );
        MockMultipartFile fileV2 = new MockMultipartFile(
                "file", "employment-v2.pdf", "application/pdf", pdfV2
        );
        mockMvc.perform(multipart("/api/v1/documents/" + docId + "/versions")
                        .file(fileV2)
                        .header("Authorization", "Bearer " + tokenA))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.data.versionNumber").value(2));

        // Delete document
        mockMvc.perform(delete("/api/v1/documents/" + docId)
                        .header("Authorization", "Bearer " + tokenA))
                .andExpect(status().isOk());

        mockMvc.perform(get("/api/v1/documents/" + docId)
                        .header("Authorization", "Bearer " + tokenA))
                .andExpect(status().isNotFound());
    }

    private String registerAndGetToken(String email, String fullName) throws Exception {
        var req = new RegisterRequest(email, "StrongPass123!", fullName, "California");
        MvcResult res = mockMvc.perform(post("/api/v1/auth/register")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(req)))
                .andExpect(status().isCreated())
                .andReturn();
        return objectMapper.readTree(res.getResponse().getContentAsString())
                .path("data").path("accessToken").asText();
    }
}
