package com.youpass.backend.service.ai.provider;

import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.web.client.RestClient;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.mock;

class LlmProviderTest {

    @Test
    @DisplayName("Kiểm tra providerName của Claude và Gemini")
    void testProviderNames() {
        RestClient restClient = mock(RestClient.class);
        ObjectMapper objectMapper = new ObjectMapper();

        ClaudeLlmProvider claudeProvider = new ClaudeLlmProvider(restClient, objectMapper);
        GeminiLlmProvider geminiProvider = new GeminiLlmProvider(restClient, objectMapper);

        assertEquals("claude", claudeProvider.getProviderName());
        assertEquals("gemini", geminiProvider.getProviderName());
    }
}
