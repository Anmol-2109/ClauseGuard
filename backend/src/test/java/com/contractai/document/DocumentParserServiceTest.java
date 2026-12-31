package com.contractai.document;

import com.contractai.document.parsing.DocumentParserService;
import com.contractai.document.parsing.ParsedDocument;
import org.apache.pdfbox.pdmodel.PDDocument;
import org.apache.pdfbox.pdmodel.PDPage;
import org.apache.pdfbox.pdmodel.PDPageContentStream;
import org.apache.pdfbox.pdmodel.font.PDType1Font;
import org.apache.pdfbox.pdmodel.font.Standard14Fonts;
import org.apache.poi.xwpf.usermodel.XWPFDocument;
import org.junit.jupiter.api.Test;

import java.io.ByteArrayOutputStream;

import static org.assertj.core.api.Assertions.assertThat;

public class DocumentParserServiceTest {

    private final DocumentParserService parser = new DocumentParserService();

    @Test
    void parsesMultiPagePdfWithPageNumbers() throws Exception {
        byte[] pdfBytes = createSamplePdf(
                "EMPLOYMENT AGREEMENT\nEffective as of January 15, 2026 between Acme Corp and Jane Doe.",
                "SECTION 5. TERMINATION\nEither party may terminate with 30 days written notice."
        );

        ParsedDocument parsed = parser.parse(pdfBytes, "application/pdf");

        assertThat(parsed.pageCount()).isEqualTo(2);
        assertThat(parsed.pages()).hasSize(2);
        assertThat(parsed.pages().get(0).pageNumber()).isEqualTo(1);
        assertThat(parsed.pages().get(0).content()).contains("EMPLOYMENT AGREEMENT");
        assertThat(parsed.pages().get(1).pageNumber()).isEqualTo(2);
        assertThat(parsed.pages().get(1).content()).contains("TERMINATION");
    }

    @Test
    void parsesDocxParagraphs() throws Exception {
        byte[] docxBytes = createSampleDocx(
                "NON-DISCLOSURE AGREEMENT",
                "This Agreement is governed by the laws of the State of New York."
        );

        ParsedDocument parsed = parser.parse(
                docxBytes,
                "application/vnd.openxmlformats-officedocument.wordprocessingml.document"
        );

        assertThat(parsed.pageCount()).isEqualTo(1);
        assertThat(parsed.fullText()).contains("NON-DISCLOSURE AGREEMENT");
        assertThat(parsed.fullText()).contains("New York");
    }

    public static byte[] createSamplePdf(String... pageTexts) throws Exception {
        try (PDDocument doc = new PDDocument(); ByteArrayOutputStream out = new ByteArrayOutputStream()) {
            PDType1Font font = new PDType1Font(Standard14Fonts.FontName.HELVETICA);
            for (String pageText : pageTexts) {
                PDPage page = new PDPage();
                doc.addPage(page);
                try (PDPageContentStream cs = new PDPageContentStream(doc, page)) {
                    cs.beginText();
                    cs.setFont(font, 11);
                    cs.setLeading(14.5f);
                    cs.newLineAtOffset(50, 720);
                    for (String line : pageText.split("\n")) {
                        cs.showText(line);
                        cs.newLine();
                    }
                    cs.endText();
                }
            }
            doc.save(out);
            return out.toByteArray();
        }
    }

    static byte[] createSampleDocx(String... paragraphs) throws Exception {
        try (XWPFDocument doc = new XWPFDocument(); ByteArrayOutputStream out = new ByteArrayOutputStream()) {
            for (String text : paragraphs) {
                var p = doc.createParagraph();
                p.createRun().setText(text);
            }
            doc.write(out);
            return out.toByteArray();
        }
    }
}
