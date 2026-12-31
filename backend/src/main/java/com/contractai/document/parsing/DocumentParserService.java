package com.contractai.document.parsing;

import com.contractai.common.BadRequestException;
import org.apache.pdfbox.Loader;
import org.apache.pdfbox.pdmodel.PDDocument;
import org.apache.pdfbox.text.PDFTextStripper;
import org.apache.poi.xwpf.usermodel.XWPFDocument;
import org.apache.poi.xwpf.usermodel.XWPFParagraph;
import org.apache.poi.xwpf.usermodel.XWPFTable;
import org.springframework.stereotype.Service;

import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.util.ArrayList;
import java.util.List;

@Service
public class DocumentParserService {

    private static final int DOCX_VIRTUAL_PAGE_CHARS = 2500;

    public ParsedDocument parse(byte[] bytes, String contentType) {
        try {
            if ("application/pdf".equalsIgnoreCase(contentType)) {
                return parsePdf(bytes);
            }
            if (contentType != null && contentType.contains("wordprocessingml")) {
                return parseDocx(bytes);
            }
            throw new BadRequestException("Unsupported content type for parsing: " + contentType);
        } catch (BadRequestException ex) {
            throw ex;
        } catch (IOException ex) {
            throw new IllegalStateException("Failed to parse document content", ex);
        }
    }

    private ParsedDocument parsePdf(byte[] bytes) throws IOException {
        List<ExtractedPage> pages = new ArrayList<>();
        StringBuilder full = new StringBuilder();

        try (PDDocument doc = Loader.loadPDF(bytes)) {
            int totalPages = doc.getNumberOfPages();
            PDFTextStripper stripper = new PDFTextStripper();

            for (int p = 1; p <= totalPages; p++) {
                stripper.setStartPage(p);
                stripper.setEndPage(p);
                String text = normalizeText(stripper.getText(doc));
                if (!text.isBlank()) {
                    pages.add(new ExtractedPage(p, detectHeading(text), text));
                    if (!full.isEmpty()) full.append("\n\n");
                    full.append("--- Page ").append(p).append(" ---\n").append(text);
                }
            }
            if (totalPages > 0 && pages.isEmpty()) {
                throw new BadRequestException("No extractable text found in PDF. Scanned image-only PDFs require OCR before upload.");
            }
            return new ParsedDocument(totalPages, full.toString(), pages);
        }
    }

    private ParsedDocument parseDocx(byte[] bytes) throws IOException {
        List<String> blocks = new ArrayList<>();
        try (XWPFDocument doc = new XWPFDocument(new ByteArrayInputStream(bytes))) {
            for (XWPFParagraph p : doc.getParagraphs()) {
                String text = normalizeText(p.getText());
                if (!text.isBlank()) {
                    blocks.add(text);
                }
            }
            for (XWPFTable table : doc.getTables()) {
                StringBuilder tableText = new StringBuilder();
                table.getRows().forEach(row -> {
                    List<String> cells = row.getTableCells().stream()
                            .map(c -> normalizeText(c.getText()))
                            .toList();
                    tableText.append(String.join(" | ", cells)).append("\n");
                });
                String t = tableText.toString().trim();
                if (!t.isBlank()) {
                    blocks.add(t);
                }
            }
        }

        List<ExtractedPage> pages = new ArrayList<>();
        StringBuilder current = new StringBuilder();
        StringBuilder full = new StringBuilder();
        int pageNum = 1;

        for (String block : blocks) {
            if (!full.isEmpty()) full.append("\n");
            full.append(block);

            if (!current.isEmpty()) current.append("\n");
            current.append(block);

            if (current.length() >= DOCX_VIRTUAL_PAGE_CHARS) {
                String pageText = current.toString().trim();
                pages.add(new ExtractedPage(pageNum++, detectHeading(pageText), pageText));
                current.setLength(0);
            }
        }
        if (!current.isEmpty()) {
            String pageText = current.toString().trim();
            pages.add(new ExtractedPage(pageNum, detectHeading(pageText), pageText));
        }

        return new ParsedDocument(pages.size(), full.toString(), pages);
    }

    private String normalizeText(String raw) {
        if (raw == null) return "";
        return raw.replace("\r\n", "\n").replace("\r", "\n").trim();
    }

    private String detectHeading(String text) {
        String[] lines = text.split("\n");
        for (String line : lines) {
            String trimmed = line.trim();
            if (!trimmed.isEmpty() && trimmed.length() <= 120) {
                return trimmed;
            }
        }
        return null;
    }
}
