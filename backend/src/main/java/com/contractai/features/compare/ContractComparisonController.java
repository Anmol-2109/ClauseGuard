package com.contractai.features.compare;

import com.contractai.common.ApiResponse;
import com.contractai.security.SecurityUtils;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.constraints.NotNull;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.*;

import java.util.UUID;

@RestController
@RequestMapping("/api/v1/contracts")
@PreAuthorize("hasAnyRole('USER', 'ADMIN')")
@Tag(name = "Contract Comparison", description = "Clause-level side-by-side contract and version comparison")
public class ContractComparisonController {

    private final ContractComparisonService comparisonService;

    public ContractComparisonController(ContractComparisonService comparisonService) {
        this.comparisonService = comparisonService;
    }

    @PostMapping("/compare")
    @Operation(summary = "Compare two contracts or two versions of the same contract")
    public ResponseEntity<ApiResponse<ContractComparisonService.ComparisonResponse>> compare(
            @RequestBody CompareRequest request
    ) {
        UUID targetDocId = request.targetDocumentId() != null ? request.targetDocumentId() : request.baseDocumentId();
        return ResponseEntity.ok(ApiResponse.ok(comparisonService.compare(
                SecurityUtils.currentUserId(),
                request.baseDocumentId(),
                targetDocId,
                request.baseVersionId(),
                request.targetVersionId()
        )));
    }

    public record CompareRequest(
            @NotNull UUID baseDocumentId,
            UUID targetDocumentId,
            UUID baseVersionId,
            UUID targetVersionId
    ) {}
}
