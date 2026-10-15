package com.youpass.backend.service.ai.provider;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.web.client.RestClient;

import java.util.*;

@RequiredArgsConstructor
@Slf4j
public class ClaudeLlmProvider implements LlmProvider {

    private final RestClient anthropicRestClient;
    private final ObjectMapper objectMapper;

    @Value("${anthropic.model:claude-3-5-sonnet-20241022}")
    private String model;

    @Override
    public String getProviderName() {
        return "claude";
    }

    @Override
    public <T> T generateStructuredOutput(
            String systemPrompt,
            String userPrompt,
            String toolOrSchemaName,
            Map<String, Object> jsonSchema,
            Class<T> responseType
    ) {
        log.info("Executing structured output via Claude ({}) with tool '{}'", model, toolOrSchemaName);

        Map<String, Object> tool = new HashMap<>();
        tool.put("name", toolOrSchemaName);
        tool.put("description", "Trích xuất dữ liệu có cấu trúc từ tài liệu đề thi");
        tool.put("input_schema", jsonSchema);

        Map<String, Object> textBlock = Map.of("type", "text", "text", userPrompt);
        List<Map<String, Object>> contentBlocks = List.of(textBlock);

        Map<String, Object> requestPayload = new HashMap<>();
        requestPayload.put("model", model);
        requestPayload.put("max_tokens", 4096);
        if (systemPrompt != null && !systemPrompt.isBlank()) {
            requestPayload.put("system", systemPrompt);
        }
        requestPayload.put("messages", List.of(Map.of("role", "user", "content", contentBlocks)));
        requestPayload.put("tools", List.of(tool));
        requestPayload.put("tool_choice", Map.of("type", "tool", "name", toolOrSchemaName));

        try {
            String responseJson = anthropicRestClient.post()
                    .body(requestPayload)
                    .retrieve()
                    .body(String.class);

            JsonNode root = objectMapper.readTree(responseJson);
            JsonNode contentArray = root.path("content");

            JsonNode toolInputNode = null;
            if (contentArray.isArray()) {
                for (JsonNode block : contentArray) {
                    if ("tool_use".equals(block.path("type").asText()) &&
                            toolOrSchemaName.equals(block.path("name").asText())) {
                        toolInputNode = block.path("input");
                        break;
                    }
                }
            }

            if (toolInputNode == null || toolInputNode.isMissingNode() || toolInputNode.isNull()) {
                throw new IllegalStateException("Claude không trả về block tool_use '" + toolOrSchemaName + "': " + responseJson);
            }

            return objectMapper.treeToValue(toolInputNode, responseType);
        } catch (Exception e) {
            log.error("Lỗi khi gọi Claude API hoặc parse kết quả: {}", e.getMessage(), e);
            throw new RuntimeException("Lỗi xử lý từ Claude AI: " + e.getMessage(), e);
        }
    }
}
