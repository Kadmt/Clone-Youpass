package com.youpass.backend.config;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.youpass.backend.service.ai.provider.ClaudeLlmProvider;
import com.youpass.backend.service.ai.provider.GeminiLlmProvider;
import com.youpass.backend.service.ai.provider.LlmProvider;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.http.client.SimpleClientHttpRequestFactory;
import org.springframework.web.client.RestClient;

import java.time.Duration;

@Configuration
public class AiProviderConfig {

    @Bean
    @ConditionalOnProperty(name = "ai.provider", havingValue = "gemini")
    public LlmProvider geminiLlmProvider(
            ObjectMapper objectMapper,
            @Value("${gemini.timeout-seconds:90}") int timeoutSeconds
    ) {
        SimpleClientHttpRequestFactory requestFactory = new SimpleClientHttpRequestFactory();
        requestFactory.setConnectTimeout(Duration.ofSeconds(timeoutSeconds));
        requestFactory.setReadTimeout(Duration.ofSeconds(timeoutSeconds));

        RestClient restClient = RestClient.builder()
                .requestFactory(requestFactory)
                .defaultHeader("Content-Type", "application/json")
                .build();

        return new GeminiLlmProvider(restClient, objectMapper);
    }

    @Bean
    @ConditionalOnProperty(name = "ai.provider", havingValue = "claude", matchIfMissing = true)
    public LlmProvider claudeLlmProvider(
            RestClient anthropicRestClient,
            ObjectMapper objectMapper
    ) {
        return new ClaudeLlmProvider(anthropicRestClient, objectMapper);
    }
}
