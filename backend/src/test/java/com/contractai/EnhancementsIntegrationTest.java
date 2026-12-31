package com.contractai;

import com.contractai.agents.PromptSafetyUtils;
import com.contractai.auth.UserRepository;
import com.contractai.auth.dto.LoginRequest;
import com.contractai.auth.dto.RegisterRequest;
import com.contractai.common.BadRequestException;
import com.contractai.document.DocumentEntity;
import com.contractai.document.DocumentRepository;
import com.contractai.document.DocumentType;
import com.contractai.document.parsing.DocumentParserService;
import com.contractai.document.storage.FileValidationService;
import com.contractai.features.reports.GeneratedReportEntity;
import com.contractai.features.reports.GeneratedReportRepository;
import com.contractai.observability.AiQuotaService;
import com.contractai.rag.DeterministicEmbeddingTestConfig;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import jakarta.servlet.http.Cookie;
import org.apache.pdfbox.pdmodel.PDDocument;
import org.apache.pdfbox.pdmodel.PDPage;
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

import java.io.ByteArrayOutputStream;
import java.nio.charset.StandardCharsets;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.multipart;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
@Import(DeterministicEmbeddingTestConfig.class)
class EnhancementsIntegrationTest {

    @Autowired private MockMvc mockMvc;
    @Autowired private ObjectMapper objectMapper;
    @Autowired private AiQuotaService aiQuotaService;
    @Autowired private FileValidationService fileValidationService;
    @Autowired private DocumentParserService documentParserService;
    @Autowired private DocumentRepository documentRepository;
    @Autowired private GeneratedReportRepository reportRepository;
    @Autowired private UserRepository userRepository;

    @Test
    void httpOnlyRefreshCookieWorksWithoutRequestBody() throws Exception {
        var req = new RegisterRequest("cookieuser@contractai.test", "StrongPass!123", "Cookie User", "US-CA");
        MvcResult regResult = mockMvc.perform(post("/api/v1/auth/register")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(req)))
                .andExpect(status().isCreated())
                .andExpect(header().exists("Set-Cookie"))
                .andReturn();

        String setCookie = regResult.getResponse().getHeader("Set-Cookie");
        assertThat(setCookie).contains("ci_refresh_token=").contains("HttpOnly");

        Cookie refreshCookie = regResult.getResponse().getCookie("ci_refresh_token");
        assertThat(refreshCookie).isNotNull();

        MvcResult refreshRes = mockMvc.perform(post("/api/v1/auth/refresh")
                        .cookie(refreshCookie))
                .andExpect(status().isOk())
                .andReturn();

        JsonNode json = objectMapper.readTree(refreshRes.getResponse().getContentAsString());
        assertThat(json.path("data").path("accessToken").asText()).isNotBlank();
    }

    @Test
    void piiRedactionAndDailyQuotaEnforced() {
        String raw = "Employee SSN 123-45-6789 and card 4111-2222-3333-4444.";
        String redacted = PromptSafetyUtils.redactPii(raw);
        assertThat(redacted).doesNotContain("123-45-6789").doesNotContain("4111-2222-3333-4444");

        UUID userId = UUID.randomUUID();
        aiQuotaService.checkQuota(userId);
        aiQuotaService.recordTokens(userId, 250_000);
        assertThatThrownBy(() -> aiQuotaService.checkQuota(userId))
                .isInstanceOf(RuntimeException.class);
    }

    @Test
    void rejectsActiveContentPdfAndScannedImagePdf() throws Exception {
        byte[] maliciousPdf = "%PDF-1.4\n1 0 obj\n<< /Type /Catalog /OpenAction << /S /JavaScript /JS (app.alert(1)) >> >>\nendobj\n%%EOF"
                .getBytes(StandardCharsets.UTF_8);
        MockMultipartFile file = new MockMultipartFile(
                "file", "malicious.pdf", "application/pdf", maliciousPdf);
        assertThatThrownBy(() -> fileValidationService.validate(file, maliciousPdf))
                .isInstanceOf(BadRequestException.class);

        try (PDDocument emptyPdf = new PDDocument(); ByteArrayOutputStream out = new ByteArrayOutputStream()) {
            emptyPdf.addPage(new PDPage());
            emptyPdf.save(out);
            byte[] emptyBytes = out.toByteArray();
            assertThatThrownBy(() -> documentParserService.parse(emptyBytes, "application/pdf"))
                    .isInstanceOf(BadRequestException.class)
                    .hasMessageContaining("OCR");
        }
    }

    @Test
    void cuadBenchmarkAndPdfReportDownloadWork() throws Exception {
        var req = new RegisterRequest("reportpdf@contractai.test", "StrongPass!123", "Report PDF User", "US-CA");
        MvcResult regResult = mockMvc.perform(post("/api/v1/auth/register")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(req)))
                .andExpect(status().isCreated())
                .andReturn();
        JsonNode authJson = objectMapper.readTree(regResult.getResponse().getContentAsString());
        String token = authJson.path("data").path("accessToken").asText();
        UUID userId = userRepository.findByEmailIgnoreCase("reportpdf@contractai.test").orElseThrow().getId();

        // Seed a report directly and download as PDF
        DocumentEntity doc = new DocumentEntity();
        doc.setUserId(userId);
        doc.setTitle("Sample Agreement");
        doc.setDocumentType(DocumentType.CONTRACT);
        doc = documentRepository.save(doc);

        GeneratedReportEntity report = new GeneratedReportEntity();
        report.setUserId(userId);
        report.setDocumentId(doc.getId());
        report.setReportType("FULL");
        report.setTitle("Sample Agreement - FULL Report");
        report.setContentMarkdown("# Sample Agreement Report\n\n## Executive Summary\n\nAll clauses reviewed.");
        report = reportRepository.save(report);

        MvcResult pdfRes = mockMvc.perform(get("/api/v1/reports/" + report.getId() + "/download?format=pdf")
                        .header("Authorization", "Bearer " + token))
                .andExpect(status().isOk())
                .andReturn();

        assertThat(pdfRes.getResponse().getContentType()).isEqualTo("application/pdf");
        byte[] pdfBytes = pdfRes.getResponse().getContentAsByteArray();
        assertThat(new String(pdfBytes, 0, 5, StandardCharsets.US_ASCII)).isEqualTo("%PDF-");

        // CUAD-style 4-mode benchmark endpoint (ADMIN only)
        var adminLogin = new LoginRequest("admin@contractai.local", "AdminPass!123");
        MvcResult adminLoginRes = mockMvc.perform(post("/api/v1/auth/login")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(adminLogin)))
                .andExpect(status().isOk())
                .andReturn();
        String adminToken = objectMapper.readTree(adminLoginRes.getResponse().getContentAsString())
                .path("data").path("accessToken").asText();

        MvcResult cuadRes = mockMvc.perform(post("/api/v1/rag/evaluate/cuad-sample?documentId=" + doc.getId())
                        .header("Authorization", "Bearer " + adminToken))
                .andExpect(status().isOk())
                .andReturn();
        JsonNode cuadJson = objectMapper.readTree(cuadRes.getResponse().getContentAsString());
        assertThat(cuadJson.path("success").asBoolean()).isTrue();
    }
}
