package com.contractai.document;

import com.contractai.common.ApiResponse;
import com.contractai.document.dto.*;
import com.contractai.security.SecurityUtils;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.multipart.MultipartFile;

import java.util.List;
import java.util.UUID;

@RestController
@RequestMapping("/api/v1/documents")
@PreAuthorize("hasAnyRole('USER', 'ADMIN')")
@Tag(name = "Documents", description = "Document upload, versioning, metadata, and ingestion status")
public class DocumentController {

    private final DocumentService documentService;

    public DocumentController(DocumentService documentService) {
        this.documentService = documentService;
    }

    @PostMapping(consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    @Operation(summary = "Upload a new PDF or DOCX agreement")
    public ResponseEntity<ApiResponse<DocumentSummaryResponse>> upload(
            @RequestPart("file") MultipartFile file,
            @RequestParam(value = "title", required = false) String title,
            @RequestParam(value = "documentType", required = false) DocumentType documentType,
            @RequestParam(value = "jurisdiction", required = false) String jurisdiction
    ) {
        var result = documentService.uploadNewDocument(
                SecurityUtils.currentUserId(), file, title, documentType, jurisdiction);
        return ResponseEntity.status(HttpStatus.CREATED)
                .body(ApiResponse.ok(result, "Document uploaded and queued for processing"));
    }

    @GetMapping
    @Operation(summary = "List all documents owned by the authenticated user")
    public ResponseEntity<ApiResponse<List<DocumentSummaryResponse>>> list(
            @RequestParam(value = "documentType", required = false) DocumentType documentType,
            @RequestParam(value = "search", required = false) String search
    ) {
        return ResponseEntity.ok(ApiResponse.ok(
                documentService.listDocuments(SecurityUtils.currentUserId(), documentType, search)));
    }

    @GetMapping("/{id}")
    @Operation(summary = "Get document details, metadata, and extracted pages")
    public ResponseEntity<ApiResponse<DocumentDetailResponse>> get(@PathVariable UUID id) {
        return ResponseEntity.ok(ApiResponse.ok(
                documentService.getDocument(SecurityUtils.currentUserId(), id)));
    }

    @PatchMapping("/{id}")
    @Operation(summary = "Rename or update document type")
    public ResponseEntity<ApiResponse<DocumentSummaryResponse>> update(
            @PathVariable UUID id,
            @Valid @RequestBody UpdateDocumentRequest request
    ) {
        return ResponseEntity.ok(ApiResponse.ok(
                documentService.updateDocument(SecurityUtils.currentUserId(), id, request)));
    }

    @DeleteMapping("/{id}")
    @Operation(summary = "Delete a document and all its versions")
    public ResponseEntity<ApiResponse<Void>> delete(@PathVariable UUID id) {
        documentService.deleteDocument(SecurityUtils.currentUserId(), id);
        return ResponseEntity.ok(ApiResponse.ok(null, "Document deleted"));
    }

    @GetMapping("/{id}/status")
    @Operation(summary = "Get document ingestion status")
    public ResponseEntity<ApiResponse<DocumentStatusResponse>> status(@PathVariable UUID id) {
        return ResponseEntity.ok(ApiResponse.ok(
                documentService.getStatus(SecurityUtils.currentUserId(), id)));
    }

    @GetMapping("/{id}/versions")
    @Operation(summary = "List all uploaded versions of a document")
    public ResponseEntity<ApiResponse<List<DocumentVersionResponse>>> versions(@PathVariable UUID id) {
        return ResponseEntity.ok(ApiResponse.ok(
                documentService.listVersions(SecurityUtils.currentUserId(), id)));
    }

    @PostMapping(value = "/{id}/versions", consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    @Operation(summary = "Upload a revised version of an existing document")
    public ResponseEntity<ApiResponse<DocumentVersionResponse>> uploadVersion(
            @PathVariable UUID id,
            @RequestPart("file") MultipartFile file,
            @RequestParam(value = "jurisdiction", required = false) String jurisdiction
    ) {
        var result = documentService.uploadNewVersion(SecurityUtils.currentUserId(), id, file, jurisdiction);
        return ResponseEntity.status(HttpStatus.CREATED)
                .body(ApiResponse.ok(result, "New document version uploaded"));
    }

    @PostMapping("/{id}/retry")
    @Operation(summary = "Retry failed document ingestion")
    public ResponseEntity<ApiResponse<DocumentStatusResponse>> retry(@PathVariable UUID id) {
        return ResponseEntity.ok(ApiResponse.ok(
                documentService.retryIngestion(SecurityUtils.currentUserId(), id), "Ingestion re-queued"));
    }

    @GetMapping("/{id}/download")
    @Operation(summary = "Download original file for the current document version")
    public ResponseEntity<byte[]> download(@PathVariable UUID id) {
        var payload = documentService.downloadCurrentVersion(SecurityUtils.currentUserId(), id);
        return ResponseEntity.ok()
                .header(HttpHeaders.CONTENT_DISPOSITION, "attachment; filename=\"" + payload.filename() + "\"")
                .contentType(MediaType.parseMediaType(payload.contentType()))
                .body(payload.bytes());
    }

    @GetMapping("/{id}/view")
    @Operation(summary = "View original file inline for the current document version")
    public ResponseEntity<byte[]> viewInline(@PathVariable UUID id) {
        var payload = documentService.downloadCurrentVersion(SecurityUtils.currentUserId(), id);
        return ResponseEntity.ok()
                .header(HttpHeaders.CONTENT_DISPOSITION, "inline; filename=\"" + payload.filename() + "\"")
                .contentType(MediaType.parseMediaType(payload.contentType()))
                .body(payload.bytes());
    }
}
