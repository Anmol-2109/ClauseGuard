package com.contractai.features.amendments;

import com.contractai.common.ApiResponse;
import com.contractai.security.SecurityUtils;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.*;

import java.util.List;
import java.util.UUID;

@RestController
@RequestMapping("/api/v1/amendments")
@PreAuthorize("hasAnyRole('USER', 'ADMIN')")
@Tag(name = "Suggested Amendments", description = "Proposed clause improvements with explicit user approval")
public class AmendmentController {

    private final AmendmentService amendmentService;

    public AmendmentController(AmendmentService amendmentService) {
        this.amendmentService = amendmentService;
    }

    @PostMapping("/suggest")
    @Operation(summary = "Generate a suggested amendment for a contract concern (saved as PENDING)")
    public ResponseEntity<ApiResponse<SuggestedAmendmentEntity>> suggest(@Valid @RequestBody SuggestRequest request) {
        return ResponseEntity.ok(ApiResponse.ok(amendmentService.suggest(
                SecurityUtils.currentUserId(),
                request.documentId(),
                request.concern(),
                request.originalClause()
        )));
    }

    @GetMapping
    @Operation(summary = "List suggested amendments for the authenticated user")
    public ResponseEntity<ApiResponse<List<SuggestedAmendmentEntity>>> list(
            @RequestParam(value = "documentId", required = false) UUID documentId
    ) {
        return ResponseEntity.ok(ApiResponse.ok(
                amendmentService.list(SecurityUtils.currentUserId(), documentId)));
    }

    @PatchMapping("/{id}")
    @Operation(summary = "Edit wording and explicitly APPROVE or REJECT a suggested amendment")
    public ResponseEntity<ApiResponse<SuggestedAmendmentEntity>> review(
            @PathVariable UUID id,
            @RequestBody ReviewRequest request
    ) {
        return ResponseEntity.ok(ApiResponse.ok(amendmentService.review(
                SecurityUtils.currentUserId(), id, request.suggestedWording(), request.approvalStatus())));
    }

    public record SuggestRequest(
            @NotNull(message = "documentId is required") UUID documentId,
            @NotBlank(message = "concern is required") @Size(max = 1000) String concern,
            @Size(max = 5000) String originalClause
    ) {}

    public record ReviewRequest(
            String suggestedWording,
            String approvalStatus
    ) {}
}
