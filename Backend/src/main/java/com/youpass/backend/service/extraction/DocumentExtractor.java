package com.youpass.backend.service.extraction;

import java.io.InputStream;

public interface DocumentExtractor {
    boolean supports(String filename, String contentType);
    String extractText(InputStream inputStream) throws Exception;
}
