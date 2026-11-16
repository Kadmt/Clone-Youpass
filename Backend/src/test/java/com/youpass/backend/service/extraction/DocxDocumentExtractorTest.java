package com.youpass.backend.service.extraction;

import org.apache.poi.xwpf.usermodel.XWPFDocument;
import org.apache.poi.xwpf.usermodel.XWPFParagraph;
import org.apache.poi.xwpf.usermodel.XWPFRun;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;

import static org.junit.jupiter.api.Assertions.*;

class DocxDocumentExtractorTest {

    private final DocxDocumentExtractor extractor = new DocxDocumentExtractor();

    @Test
    void rejectsCorruptDocx() {
        assertThrows(Exception.class, () -> extractor.extractText(new ByteArrayInputStream(new byte[]{1, 2, 3})));
    }

    @Test
    @DisplayName("Kiểm tra supports định dạng docx")
    void testSupports() {
        assertTrue(extractor.supports("test.docx", null));
        assertTrue(extractor.supports("test.DOCX", null));
        assertFalse(extractor.supports("test.pdf", null));
        assertFalse(extractor.supports("test.txt", null));
    }

    @Test
    @DisplayName("Kiểm tra trích xuất text từ tài liệu Word XWPFDocument")
    void testExtractText() throws Exception {
        byte[] docxBytes;
        try (XWPFDocument document = new XWPFDocument()) {
            XWPFParagraph p1 = document.createParagraph();
            XWPFRun r1 = p1.createRun();
            r1.setText("READING PASSAGE 1: Urban Farming");

            XWPFParagraph p2 = document.createParagraph();
            XWPFRun r2 = p2.createRun();
            r2.setText("Questions 1-5: Write TRUE, FALSE or NOT GIVEN");

            ByteArrayOutputStream out = new ByteArrayOutputStream();
            document.write(out);
            docxBytes = out.toByteArray();
        }

        String extracted = extractor.extractText(new ByteArrayInputStream(docxBytes));

        assertNotNull(extracted);
        assertTrue(extracted.contains("READING PASSAGE 1: Urban Farming"));
        assertTrue(extracted.contains("Questions 1-5: Write TRUE, FALSE or NOT GIVEN"));
    }
}
