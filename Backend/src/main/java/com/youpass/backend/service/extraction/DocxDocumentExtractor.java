package com.youpass.backend.service.extraction;

import lombok.extern.slf4j.Slf4j;
import org.apache.poi.xwpf.usermodel.*;
import org.springframework.stereotype.Component;

import java.io.InputStream;

@Component
@Slf4j
public class DocxDocumentExtractor implements DocumentExtractor {

    @Override
    public boolean supports(String filename, String contentType) {
        if (filename != null && filename.toLowerCase(java.util.Locale.ROOT).endsWith(".docx")) {
            return true;
        }
        return "application/vnd.openxmlformats-officedocument.wordprocessingml.document".equalsIgnoreCase(contentType);
    }

    @Override
    public String extractText(InputStream inputStream) throws Exception {
        log.info("Extracting text from DOCX document via Apache POI");
        try (XWPFDocument document = new XWPFDocument(inputStream)) {
            StringBuilder sb = new StringBuilder();

            for (IBodyElement element : document.getBodyElements()) {
                if (element instanceof XWPFParagraph para) {
                    String text = para.getText();
                    if (text != null && !text.isBlank()) {
                        sb.append(text.trim()).append("\n");
                    }
                } else if (element instanceof XWPFTable table) {
                    for (XWPFTableRow row : table.getRows()) {
                        StringBuilder rowText = new StringBuilder();
                        for (XWPFTableCell cell : row.getTableCells()) {
                            String cellText = cell.getText();
                            if (cellText != null) {
                                if (!rowText.isEmpty()) {
                                    rowText.append(" | ");
                                }
                                rowText.append(cellText.trim());
                            }
                        }
                        if (!rowText.isEmpty()) {
                            sb.append(rowText).append("\n");
                        }
                    }
                }
            }
            return sb.toString();
        }
    }
}
