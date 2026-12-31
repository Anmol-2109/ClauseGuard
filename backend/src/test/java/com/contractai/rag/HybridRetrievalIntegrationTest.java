package com.contractai.rag;

import com.contractai.auth.dto.RegisterRequest;
import com.contractai.document.DocumentParserServiceTest;
import com.contractai.rag.eval.RagEvaluationService;
import com.contractai.rag.vector.VectorSearchFilter;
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
import java.util.Set;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
@Import(DeterministicEmbeddingTestConfig.class)
class HybridRetrievalIntegrationTest {

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private ObjectMapper objectMapper;

    @Autowired
    private DocumentChunkRepository chunkRepository;

    @Autowired
    private HybridRetrievalService retrievalService;

    @Autowired
    private RagEvaluationService evaluationService;

    @Test
    void hybridSearchParentContextCrossUserIsolationAndFourModeBenchmark() throws Exception {
        var authA = register("ragA@contractai.test", "RAG User A");
        var authB = register("ragB@contractai.test", "RAG User B");

        byte[] contractPdf = DocumentParserServiceTest.createSamplePdf(
                "SECTION 1. CONFIDENTIALITY\nEmployee shall keep all proprietary company information strictly confidential.",
                "SECTION 5. TERMINATION\nEither party may terminate this agreement with 30 days written notice.",
                "SECTION 8. LIMITATION OF LIABILITY\nTotal aggregate liability shall not exceed fees paid in the preceding 12 months."
        );

        MockMultipartFile file = new MockMultipartFile(
                "file", "msa.pdf", "application/pdf", contractPdf);

        MvcResult uploadRes = mockMvc.perform(multipart("/api/v1/documents")
                        .file(file)
                        .param("title", "Master Services Agreement")
                        .header("Authorization", "Bearer " + authA.token()))
                .andExpect(status().isCreated())
                .andReturn();

        UUID docId = UUID.fromString(objectMapper.readTree(uploadRes.getResponse().getContentAsString())
                .path("data").path("id").asText());

        // Wait for async ingestion + RAG indexing
        String statusValue = "";
        for (int i = 0; i < 40; i++) {
            MvcResult st = mockMvc.perform(get("/api/v1/documents/" + docId + "/status")
                            .header("Authorization", "Bearer " + authA.token()))
                    .andReturn();
            statusValue = objectMapper.readTree(st.getResponse().getContentAsString())
                    .path("data").path("status").asText();
            if ("COMPLETED".equals(statusValue) || "FAILED".equals(statusValue)) break;
            Thread.sleep(100);
        }
        assertThat(statusValue).isEqualTo("COMPLETED");

        List<DocumentChunkEntity> childChunks = chunkRepository
                .findByDocumentIdAndUserIdAndChunkLevelOrderByChunkIndexAsc(docId, authA.userId(), "CHILD");
        assertThat(childChunks).hasSizeGreaterThanOrEqualTo(3);

        // Find the termination chunk ID for benchmark verification
        UUID terminationChunkId = childChunks.stream()
                .filter(c -> c.getContent().toLowerCase().contains("30 days written notice"))
                .findFirst()
                .orElseThrow()
                .getId();

        // 1. Hybrid RRF + Rerank retrieval
        List<RetrievedEvidence> hits = retrievalService.retrieve(
                "How much notice is required for termination?",
                new VectorSearchFilter(authA.userId(), docId, null, null, null),
                3,
                HybridRetrievalService.RetrievalMode.HYBRID_RRF_RERANK
        );
        assertThat(hits).isNotEmpty();
        assertThat(hits.get(0).chunkId()).isEqualTo(terminationChunkId);
        assertThat(hits.get(0).pageNumber()).isEqualTo(2);
        assertThat(hits.get(0).parentContext()).contains("SECTION 5. TERMINATION");

        // 2. Cross-user isolation: User B must get 0 results
        List<RetrievedEvidence> crossUserHits = retrievalService.retrieve(
                "30 days written notice",
                new VectorSearchFilter(authB.userId(), null, null, null, null),
                5,
                HybridRetrievalService.RetrievalMode.HYBRID_RRF_RERANK
        );
        assertThat(crossUserHits).isEmpty();

        // 3. 4-Mode Benchmark
        var benchmarkCases = List.of(
                new RagEvaluationService.BenchmarkCase("termination 30 days written notice", Set.of(terminationChunkId))
        );
        var modeResults = evaluationService.benchmarkAllModes(
                authA.userId(), "unit-contract-bench", docId, benchmarkCases, 3);
        assertThat(modeResults).hasSize(4);
        assertThat(modeResults.stream().map(RagEvaluationService.ModeResult::mode))
                .containsExactly(
                        HybridRetrievalService.RetrievalMode.DENSE_ONLY,
                        HybridRetrievalService.RetrievalMode.BM25_ONLY,
                        HybridRetrievalService.RetrievalMode.HYBRID_RRF,
                        HybridRetrievalService.RetrievalMode.HYBRID_RRF_RERANK
                );
        assertThat(modeResults.get(3).recallAtK()).isEqualTo(1.0);
        assertThat(modeResults.get(3).mrr()).isEqualTo(1.0);
    }

    private record AuthInfo(UUID userId, String token) {}

    private AuthInfo register(String email, String name) throws Exception {
        var req = new RegisterRequest(email, "StrongPass123!", name, "California");
        MvcResult res = mockMvc.perform(post("/api/v1/auth/register")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(req)))
                .andExpect(status().isCreated())
                .andReturn();
        JsonNode data = objectMapper.readTree(res.getResponse().getContentAsString()).path("data");
        return new AuthInfo(
                UUID.fromString(data.path("user").path("userId").asText()),
                data.path("accessToken").asText()
        );
    }
}
