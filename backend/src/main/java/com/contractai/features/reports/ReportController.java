package com.contractai.features.reports;

import com.contractai.common.ApiResponse;
import com.contractai.security.SecurityUtils;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.constraints.NotNull;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.*;

import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.UUID;

@RestController
@RequestMapping("/api/v1/reports")
@PreAuthorize("hasAnyRole('USER', 'ADMIN')")
@Tag(name = "Reports", description = "Generate and download contract analysis, risk, compliance, and amendment reports")
public class ReportController {

    private final ReportService reportService;

    public ReportController(ReportService reportService) {
        this.reportService = reportService;
    }

    @PostMapping
    @Operation(summary = "Generate a structured report for an owned document")
    public ResponseEntity<ApiResponse<GeneratedReportEntity>> generate(@RequestBody CreateReportRequest request) {
        return ResponseEntity.ok(ApiResponse.ok(reportService.generate(
                SecurityUtils.currentUserId(), request.documentId(), request.reportType())));
    }

    @GetMapping
    @Operation(summary = "List generated reports for the authenticated user")
    public ResponseEntity<ApiResponse<List<GeneratedReportEntity>>> list() {
        return ResponseEntity.ok(ApiResponse.ok(reportService.list(SecurityUtils.currentUserId())));
    }

    @GetMapping("/{id}")
    @Operation(summary = "Get a generated report by ID")
    public ResponseEntity<ApiResponse<GeneratedReportEntity>> get(@PathVariable UUID id) {
        return ResponseEntity.ok(ApiResponse.ok(reportService.get(SecurityUtils.currentUserId(), id)));
    }

    @GetMapping("/{id}/download")
    @Operation(summary = "Download a generated report as Markdown or PDF")
    public ResponseEntity<byte[]> download(
            @PathVariable UUID id,
            @RequestParam(defaultValue = "md") String format
    ) {
        GeneratedReportEntity report = reportService.get(SecurityUtils.currentUserId(), id);
        String baseName = report.getTitle().replaceAll("[^a-zA-Z0-9._-]", "_");
        if ("pdf".equalsIgnoreCase(format)) {
            byte[] pdfBytes = reportService.exportPdf(report);
            return ResponseEntity.ok()
                    .header(HttpHeaders.CONTENT_DISPOSITION, "attachment; filename=\"" + baseName + ".pdf\"")
                    .contentType(MediaType.APPLICATION_PDF)
                    .body(pdfBytes);
        }
        return ResponseEntity.ok()
                .header(HttpHeaders.CONTENT_DISPOSITION, "attachment; filename=\"" + baseName + ".md\"")
                .contentType(MediaType.TEXT_MARKDOWN)
                .body(report.getContentMarkdown().getBytes(StandardCharsets.UTF_8));
    }

    public record CreateReportRequest(@NotNull UUID documentId, String reportType) {}
}
