package com.contractai.features.compliance;

import com.contractai.common.ApiResponse;
import com.contractai.security.SecurityUtils;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.constraints.NotNull;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.*;

import java.util.List;
import java.util.UUID;

@RestController
@RequestMapping("/api/v1/compliance")
@PreAuthorize("hasAnyRole('USER', 'ADMIN')")
@Tag(name = "Compliance", description = "Jurisdiction-aware policy and regulatory compliance matrix")
public class ComplianceController {

    private final ComplianceService complianceService;

    public ComplianceController(ComplianceService complianceService) {
        this.complianceService = complianceService;
    }

    @PostMapping("/check")
    @Operation(summary = "Run a compliance check on an uploaded contract")
    public ResponseEntity<ApiResponse<ComplianceCheckEntity>> check(@RequestBody ComplianceCheckRequest request) {
        return ResponseEntity.ok(ApiResponse.ok(complianceService.runComplianceCheck(
                SecurityUtils.currentUserId(),
                request.documentId(),
                request.jurisdiction(),
                request.requirements()
        )));
    }

    @GetMapping
    @Operation(summary = "List user's compliance checks")
    public ResponseEntity<ApiResponse<List<ComplianceCheckEntity>>> list() {
        return ResponseEntity.ok(ApiResponse.ok(complianceService.list(SecurityUtils.currentUserId())));
    }

    @GetMapping("/{id}")
    @Operation(summary = "Get a compliance check matrix by ID")
    public ResponseEntity<ApiResponse<ComplianceCheckEntity>> get(@PathVariable UUID id) {
        return ResponseEntity.ok(ApiResponse.ok(complianceService.get(SecurityUtils.currentUserId(), id)));
    }

    public record ComplianceCheckRequest(
            @NotNull UUID documentId,
            String jurisdiction,
            List<String> requirements
    ) {}
}
