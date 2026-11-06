package com.youpass.backend.service.ai.provider;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;
import org.springframework.web.client.RestClient;

import java.util.*;

// file cũ do không dùng Spring AI - bỏ trong tương lai
@RequiredArgsConstructor
@Slf4j
@Component("GeminiProvider")
public class GeminiLlmProvider implements LlmProvider {

    private final RestClient restClient;
    private final ObjectMapper objectMapper;

    @Value("${gemini.api-url:https://generativelanguage.googleapis.com/v1beta}")
    private String apiUrl;

    @Value("${gemini.api-key:}")
    private String apiKey;

    @Value("${gemini.model:gemini-1.5-pro}")
    private String model;

    @Override
    public String getProviderName() {
        return "gemini";
    }

    @Override
    public <T> T generateStructuredOutput(
            String systemPrompt,
            String userPrompt,
            String toolOrSchemaName,
            Map<String, Object> jsonSchema,
            Class<T> responseType
    ) {
        log.info("Executing structured output via Google Gemini ({})", model);

        String fullPrompt = (systemPrompt != null && !systemPrompt.isBlank())
                ? systemPrompt + "\n\n=== USER INPUT ===\n" + userPrompt
                : userPrompt;

        Map<String, Object> part = Map.of("text", fullPrompt);
        Map<String, Object> content = Map.of("role", "user", "parts", List.of(part));

        Map<String, Object> generationConfig = new HashMap<>();
        generationConfig.put("responseMimeType", "application/json");
        generationConfig.put("temperature", 0.1);
        if (jsonSchema != null && !jsonSchema.isEmpty()) {
            generationConfig.put("responseSchema", jsonSchema);
        }

        Map<String, Object> requestPayload = new HashMap<>();
        requestPayload.put("contents", List.of(content));
        requestPayload.put("generationConfig", generationConfig);

        String url = String.format("%s/models/%s:generateContent?key=%s", apiUrl, model, apiKey);

        try {
            String responseJson = restClient.post()
                    .uri(url)
                    .body(requestPayload)
                    .retrieve()
                    .body(String.class);

            JsonNode root = objectMapper.readTree(responseJson);
            JsonNode candidates = root.path("candidates");
            if (!candidates.isArray() || candidates.isEmpty()) {
                throw new IllegalStateException("Google Gemini không trả về candidate nào: " + responseJson);
            }

            JsonNode parts = candidates.get(0).path("content").path("parts");
            if (!parts.isArray() || parts.isEmpty()) {
                throw new IllegalStateException("Google Gemini candidate không chứa content parts: " + responseJson);
            }

            String text = parts.get(0).path("text").asText();
            if (text == null || text.isBlank()) {
                throw new IllegalStateException("Nội dung text JSON từ Gemini bị rỗng.");
            }

            return objectMapper.readValue(text, responseType);
        } catch (Exception e) {
            log.error("Lỗi khi gọi Google Gemini API hoặc parse kết quả: {}", e.getMessage(), e);
            throw new RuntimeException("Lỗi xử lý từ Google Gemini AI: " + e.getMessage(), e);
        }
    }
}
