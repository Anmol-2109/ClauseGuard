package com.contractai.features.reports;

import com.contractai.common.ResourceNotFoundException;
import com.contractai.document.DocumentEntity;
import com.contractai.document.DocumentRepository;
import com.contractai.features.amendments.SuggestedAmendmentRepository;
import com.contractai.features.analysis.AnalysisRepository;
import com.contractai.features.analysis.RiskFindingRepository;
import com.contractai.features.compliance.ComplianceCheckRepository;
import org.apache.pdfbox.pdmodel.PDDocument;
import org.apache.pdfbox.pdmodel.PDPage;
import org.apache.pdfbox.pdmodel.PDPageContentStream;
import org.apache.pdfbox.pdmodel.common.PDRectangle;
import org.apache.pdfbox.pdmodel.font.PDType1Font;
import org.apache.pdfbox.pdmodel.font.Standard14Fonts;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

@Service
public class ReportService {

    private final DocumentRepository documentRepository;
    private final GeneratedReportRepository reportRepository;
    private final AnalysisRepository analysisRepository;
    private final RiskFindingRepository riskFindingRepository;
    private final ComplianceCheckRepository complianceRepository;
    private final SuggestedAmendmentRepository amendmentRepository;

    public ReportService(
            DocumentRepository documentRepository,
            GeneratedReportRepository reportRepository,
            AnalysisRepository analysisRepository,
            RiskFindingRepository riskFindingRepository,
            ComplianceCheckRepository complianceRepository,
            SuggestedAmendmentRepository amendmentRepository
    ) {
        this.documentRepository = documentRepository;
        this.reportRepository = reportRepository;
        this.analysisRepository = analysisRepository;
        this.riskFindingRepository = riskFindingRepository;
        this.complianceRepository = complianceRepository;
        this.amendmentRepository = amendmentRepository;
    }

    @Transactional
    public GeneratedReportEntity generate(UUID userId, UUID documentId, String reportType) {
        DocumentEntity doc = documentRepository.findByIdAndUserId(documentId, userId)
                .orElseThrow(() -> new ResourceNotFoundException("Document not found"));

        String type = reportType != null ? reportType.toUpperCase() : "FULL";
        StringBuilder md = new StringBuilder();
        md.append("# Contract Intelligence Report: ").append(doc.getTitle()).append("\n\n");
        md.append("- **Report Type**: ").append(type).append("\n");
        md.append("- **Generated At**: ").append(Instant.now()).append("\n");
        md.append("- **Disclaimer**: Informational AI-assisted analysis only; not legal advice.\n\n");

        var analyses = analysisRepository.findByUserIdOrderByCreatedAtDesc(userId).stream()
                .filter(a -> a.getDocumentId().equals(documentId))
                .toList();
        if (!analyses.isEmpty()) {
            md.append("## Executive Summary\n\n")
                    .append(analyses.get(0).getExecutiveSummary()).append("\n\n");
        }

        var risks = riskFindingRepository.findTop50ByUserIdOrderByRiskScoreDescCreatedAtDesc(userId);
        if (!risks.isEmpty() && (type.equals("FULL") || type.equals("RISK"))) {
            md.append("## Risk Findings\n\n");
            for (var r : risks) {
                md.append("- **").append(r.getRiskTitle()).append("** (")
                        .append(r.getRiskBand()).append(", Score ").append(r.getRiskScore())
                        .append("/25, Page ").append(r.getPageNumber()).append("): ")
                        .append(r.getExplanation()).append("\n");
            }
            md.append("\n");
        }

        var amendments = amendmentRepository.findByUserIdAndDocumentIdOrderByCreatedAtDesc(userId, documentId);
        if (!amendments.isEmpty() && (type.equals("FULL") || type.equals("AMENDMENTS"))) {
            md.append("## Suggested Amendments\n\n");
            for (var a : amendments) {
                md.append("- **Status**: ").append(a.getApprovalStatus())
                        .append(" | **Concern**: ").append(a.getConcern()).append("\n")
                        .append("  - **Suggested Wording**: ").append(a.getSuggestedWording()).append("\n");
            }
            md.append("\n");
        }

        var checks = complianceRepository.findByUserIdOrderByCreatedAtDesc(userId).stream()
                .filter(c -> c.getDocumentId().equals(documentId))
                .toList();
        if (!checks.isEmpty() && (type.equals("FULL") || type.equals("COMPLIANCE"))) {
            md.append("## Compliance Checks\n\n")
                    .append("Latest check jurisdiction: ")
                    .append(checks.get(0).getJurisdiction() != null ? checks.get(0).getJurisdiction() : "Unspecified")
                    .append("\n\n");
        }

        GeneratedReportEntity report = new GeneratedReportEntity();
        report.setUserId(userId);
        report.setDocumentId(documentId);
        report.setReportType(type);
        report.setTitle(doc.getTitle() + " - " + type + " Report");
        report.setContentMarkdown(md.toString());
        return reportRepository.save(report);
    }

    @Transactional(readOnly = true)
    public List<GeneratedReportEntity> list(UUID userId) {
        return reportRepository.findByUserIdOrderByCreatedAtDesc(userId);
    }

    @Transactional(readOnly = true)
    public GeneratedReportEntity get(UUID userId, UUID reportId) {
        return reportRepository.findByIdAndUserId(reportId, userId)
                .orElseThrow(() -> new ResourceNotFoundException("Report not found"));
    }

    public byte[] exportPdf(GeneratedReportEntity report) {
        try (PDDocument doc = new PDDocument(); ByteArrayOutputStream out = new ByteArrayOutputStream()) {
            PDType1Font regularFont = new PDType1Font(Standard14Fonts.FontName.HELVETICA);
            PDType1Font boldFont = new PDType1Font(Standard14Fonts.FontName.HELVETICA_BOLD);

            float margin = 50f;
            float yStart = PDRectangle.LETTER.getHeight() - margin;
            float leading = 14f;
            int maxCharsPerLine = 88;

            List<String> lines = new ArrayList<>();
            String raw = report.getContentMarkdown() != null ? report.getContentMarkdown() : "";
            for (String paragraph : raw.split("\r?\n")) {
                String clean = paragraph.replaceAll("[^\\x20-\\x7E]", " ").trim();
                if (clean.isEmpty()) {
                    lines.add("");
                    continue;
                }
                while (clean.length() > maxCharsPerLine) {
                    int breakAt = clean.lastIndexOf(' ', maxCharsPerLine);
                    if (breakAt <= 0) breakAt = maxCharsPerLine;
                    lines.add(clean.substring(0, breakAt).trim());
                    clean = clean.substring(breakAt).trim();
                }
                if (!clean.isEmpty()) {
                    lines.add(clean);
                }
            }

            PDPage page = new PDPage(PDRectangle.LETTER);
            doc.addPage(page);
            PDPageContentStream cs = new PDPageContentStream(doc, page);
            cs.beginText();
            cs.setFont(boldFont, 14);
            cs.newLineAtOffset(margin, yStart);
            String title = (report.getTitle() != null ? report.getTitle() : "Contract Report")
                    .replaceAll("[^\\x20-\\x7E]", " ");
            cs.showText(title.length() > 80 ? title.substring(0, 80) : title);
            cs.newLineAtOffset(0, -leading * 1.6f);
            float y = yStart - leading * 1.6f;

            for (String line : lines) {
                if (y < margin + leading) {
                    cs.endText();
                    cs.close();
                    page = new PDPage(PDRectangle.LETTER);
                    doc.addPage(page);
                    cs = new PDPageContentStream(doc, page);
                    cs.beginText();
                    cs.newLineAtOffset(margin, yStart);
                    y = yStart;
                }
                boolean isHeading = line.startsWith("#");
                String display = line.replaceAll("^#+\\s*", "").replace("**", "");
                cs.setFont(isHeading ? boldFont : regularFont, isHeading ? 11.5f : 10f);
                if (!display.isEmpty()) {
                    cs.showText(display);
                }
                cs.newLineAtOffset(0, -leading);
                y -= leading;
            }
            cs.endText();
            cs.close();

            doc.save(out);
            return out.toByteArray();
        } catch (IOException e) {
            throw new IllegalStateException("Failed to generate PDF report", e);
        }
    }
}
