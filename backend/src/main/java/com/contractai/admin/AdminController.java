package com.contractai.admin;

import com.contractai.common.ApiResponse;
import com.contractai.security.SecurityUtils;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.*;

import java.util.List;
import java.util.Map;
import java.util.UUID;

@RestController
@RequestMapping("/api/v1/admin")
@PreAuthorize("hasRole('ADMIN')")
@Tag(name = "Admin & Observability", description = "Production observability, DLQ management, and user role/quota administration (ADMIN only)")
public class AdminController {

    private final AdminService adminService;

    public AdminController(AdminService adminService) {
        this.adminService = adminService;
    }

    @GetMapping("/observability/overview")
    @Operation(summary = "Get platform-wide health, Micrometer metrics, queue/DLQ depth, agent traces, audit logs, and RAG benchmarks")
    public ResponseEntity<ApiResponse<AdminService.ObservabilityOverview>> overview() {
        return ResponseEntity.ok(ApiResponse.ok(adminService.getObservabilityOverview()));
    }

    @PostMapping("/observability/dlq/requeue")
    @Operation(summary = "Requeue all dead-letter ingestion jobs back into the active Redis queue")
    public ResponseEntity<ApiResponse<Map<String, Integer>>> requeueDlq() {
        int moved = adminService.requeueDlq(SecurityUtils.currentUserId());
        return ResponseEntity.ok(ApiResponse.ok(Map.of("requeued", moved), "DLQ requeued"));
    }

    @PostMapping("/observability/documents/{versionId}/retry")
    @Operation(summary = "Retry a failed document version ingestion")
    public ResponseEntity<ApiResponse<Void>> retryVersion(@PathVariable UUID versionId) {
        adminService.retryFailedVersion(SecurityUtils.currentUserId(), versionId);
        return ResponseEntity.ok(ApiResponse.ok(null, "Document version re-queued"));
    }

    @GetMapping("/users")
    @Operation(summary = "List all users with roles, account status, and daily AI token quota usage")
    public ResponseEntity<ApiResponse<List<AdminService.AdminUserItem>>> listUsers() {
        return ResponseEntity.ok(ApiResponse.ok(adminService.listUsers()));
    }

    @PatchMapping("/users/{userId}/role")
    @Operation(summary = "Update a user's role (USER or ADMIN)")
    public ResponseEntity<ApiResponse<AdminService.AdminUserItem>> updateRole(
            @PathVariable UUID userId,
            @Valid @RequestBody UpdateRoleRequest request
    ) {
        return ResponseEntity.ok(ApiResponse.ok(
                adminService.updateUserRole(SecurityUtils.currentUserId(), userId, request.role()),
                "User role updated"));
    }

    @PatchMapping("/users/{userId}/status")
    @Operation(summary = "Enable or disable a user account")
    public ResponseEntity<ApiResponse<AdminService.AdminUserItem>> updateStatus(
            @PathVariable UUID userId,
            @RequestBody UpdateStatusRequest request
    ) {
        return ResponseEntity.ok(ApiResponse.ok(
                adminService.updateUserStatus(SecurityUtils.currentUserId(), userId, request.enabled()),
                "User status updated"));
    }

    @PostMapping("/users/{userId}/quota/reset")
    @Operation(summary = "Reset a user's daily AI token quota")
    public ResponseEntity<ApiResponse<Void>> resetQuota(@PathVariable UUID userId) {
        adminService.resetUserQuota(SecurityUtils.currentUserId(), userId);
        return ResponseEntity.ok(ApiResponse.ok(null, "Daily AI quota reset"));
    }

    public record UpdateRoleRequest(@NotBlank String role) {}

    public record UpdateStatusRequest(boolean enabled) {}
}
