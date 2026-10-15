package com.youpass.backend.service.extraction;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.web.multipart.MultipartFile;

import java.io.InputStream;
import java.util.List;

@Service
@RequiredArgsConstructor
@Slf4j
public class DocumentExtractionManager {

    private final List<DocumentExtractor> extractors;

    public String extractText(MultipartFile file) throws Exception {
        if (file == null || file.isEmpty()) {
            throw new IllegalArgumentException("File tải lên không được để trống.");
        }

        String filename = file.getOriginalFilename();
        String contentType = file.getContentType();

        try (InputStream inputStream = file.getInputStream()) {
            return extractText(inputStream, filename, contentType);
        }
    }

    public String extractText(InputStream inputStream, String filename, String contentType) throws Exception {
        for (DocumentExtractor extractor : extractors) {
            if (extractor.supports(filename, contentType)) {
                log.info("Found matching extractor '{}' for file '{}'", extractor.getClass().getSimpleName(), filename);
                return extractor.extractText(inputStream);
            }
        }

        throw new IllegalArgumentException("Định dạng file không được hỗ trợ: " + filename + 
                ". Hệ thống hiện tại hỗ trợ định dạng Microsoft Word (.docx).");
    }
}
