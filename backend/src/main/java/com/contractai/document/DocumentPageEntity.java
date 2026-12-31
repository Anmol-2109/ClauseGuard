package com.contractai.document;

import jakarta.persistence.*;
import java.util.UUID;

@Entity
@Table(name = "document_pages")
public class DocumentPageEntity {

    @Id
    private UUID id;

    @Column(name = "document_version_id", nullable = false)
    private UUID documentVersionId;

    @Column(name = "page_number", nullable = false)
    private int pageNumber;

    @Column(length = 255)
    private String heading;

    @Column(nullable = false, columnDefinition = "TEXT")
    private String content;

    @PrePersist
    void onCreate() {
        if (id == null) id = UUID.randomUUID();
    }

    public UUID getId() { return id; }
    public void setId(UUID id) { this.id = id; }
    public UUID getDocumentVersionId() { return documentVersionId; }
    public void setDocumentVersionId(UUID documentVersionId) { this.documentVersionId = documentVersionId; }
    public int getPageNumber() { return pageNumber; }
    public void setPageNumber(int pageNumber) { this.pageNumber = pageNumber; }
    public String getHeading() { return heading; }
    public void setHeading(String heading) { this.heading = heading; }
    public String getContent() { return content; }
    public void setContent(String content) { this.content = content; }
}
