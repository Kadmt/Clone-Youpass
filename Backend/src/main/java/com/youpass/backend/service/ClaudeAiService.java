package com.youpass.backend.service;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.youpass.backend.dto.response.writing.ClaudeEvaluationResult;
import com.youpass.backend.dto.response.writing.InlineErrorDto;
import com.youpass.backend.entity.WritingPrompt;
import com.youpass.backend.enums.WritingTaskNumber;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;
import org.springframework.web.client.RestClient;

import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.time.Duration;
import java.util.*;

@Service
@RequiredArgsConstructor
@Slf4j
public class ClaudeAiService {

    private final RestClient anthropicRestClient;
    private final ObjectMapper objectMapper;

    @Value("${anthropic.model:claude-3-5-sonnet-20241022}")
    private String model;

    public ClaudeEvaluationResult evaluateWriting(WritingPrompt prompt, String essay) {
        String systemPrompt = buildSystemPrompt(prompt);
        List<Map<String, Object>> contentBlocks = new ArrayList<>();

        // Nếu là Task 1 và có ảnh, tải ảnh và chèn block image (Claude Vision)
        if (prompt.getTaskNumber() == WritingTaskNumber.TASK1 && prompt.getImageUrl() != null && !prompt.getImageUrl().isBlank()) {
            ImageData img = loadImageData(prompt.getImageUrl());
            if (img != null) {
                Map<String, Object> imageBlock = new HashMap<>();
                imageBlock.put("type", "image");
                Map<String, Object> source = new HashMap<>();
                source.put("type", "base64");
                source.put("media_type", img.mediaType());
                source.put("data", img.base64Data());
                imageBlock.put("source", source);
                contentBlocks.add(imageBlock);
                log.info("Attached image for Task 1 prompt id: {}", prompt.getId());
            }
        }

        // Nội dung đề bài & bài viết của học viên
        String userPromptText = buildUserPromptText(prompt, essay);
        Map<String, Object> textBlock = new HashMap<>();
        textBlock.put("type", "text");
        textBlock.put("text", userPromptText);
        contentBlocks.add(textBlock);

        // Tạo tool schema để bắt buộc Claude trả về structured JSON
        Map<String, Object> tool = buildEvaluationToolDefinition();

        Map<String, Object> requestPayload = new HashMap<>();
        requestPayload.put("model", model);
        requestPayload.put("max_tokens", 4096);
        requestPayload.put("system", systemPrompt);
        requestPayload.put("messages", List.of(Map.of("role", "user", "content", contentBlocks)));
        requestPayload.put("tools", List.of(tool));
        requestPayload.put("tool_choice", Map.of("type", "tool", "name", "submit_ielts_evaluation"));

        log.info("Calling Anthropic Messages API for prompt id: {} (Task: {})", prompt.getId(), prompt.getTaskNumber());

        String responseJson = anthropicRestClient.post()
                .body(requestPayload)
                .retrieve()
                .body(String.class);

        return parseEvaluationResult(responseJson);
    }

    ClaudeEvaluationResult parseEvaluationResult(String responseJson) {
        try {
            JsonNode root = objectMapper.readTree(responseJson);
            JsonNode contentArray = root.path("content");

            JsonNode toolInputNode = null;
            if (contentArray.isArray()) {
                for (JsonNode block : contentArray) {
                    if ("tool_use".equals(block.path("type").asText()) &&
                            "submit_ielts_evaluation".equals(block.path("name").asText())) {
                        toolInputNode = block.path("input");
                        break;
                    }
                }
            }

            if (toolInputNode == null || toolInputNode.isMissingNode() || toolInputNode.isNull()) {
                throw new IllegalStateException("Anthropic response did not contain tool_use block: " + responseJson);
            }

            ClaudeEvaluationResult result = objectMapper.treeToValue(toolInputNode, ClaudeEvaluationResult.class);

            // Đảm bảo Overall Band tính theo đúng chuẩn IELTS: làm tròn đến 0.5 gần nhất
            double avg = (result.getTaskResponseScore() + result.getCoherenceScore()
                    + result.getLexicalScore() + result.getGrammarScore()) / 4.0;
            double roundedOverall = Math.round(avg * 2.0) / 2.0;
            result.setOverallBand(roundedOverall);

            if (result.getInlineErrors() == null) {
                result.setInlineErrors(Collections.emptyList());
            }

            return result;
        } catch (Exception e) {
            log.error("Failed to parse Anthropic evaluation response: {}", e.getMessage(), e);
            throw new RuntimeException("Lỗi khi xử lý kết quả chấm từ Claude AI: " + e.getMessage(), e);
        }
    }

    private String buildSystemPrompt(WritingPrompt prompt) {
        return """
                Bạn là một Giám khảo chấm thi IELTS Writing cao cấp (Senior IELTS Examiner) của British Council / IDP.
                Nhiệm vụ của bạn là đánh giá và chấm điểm bài viết của thí sinh theo đúng IELTS Writing Band Descriptors chính thức.
                
                Quy tắc chấm điểm:
                1. Điểm cho 4 tiêu chí phải là bội số của 0.5 (từ 0.0 đến 9.0):
                   - Task Achievement (với Task 1) hoặc Task Response (với Task 2)
                   - Coherence and Cohesion (CC)
                   - Lexical Resource (LR)
                   - Grammatical Range and Accuracy (GRA)
                2. Điểm Overall Band là trung bình cộng của 4 tiêu chí, làm tròn theo quy tắc IELTS (.25 làm tròn lên .5, .75 làm tròn lên 1.0).
                3. Đưa ra nhận xét chi tiết, mang tính xây dựng bằng tiếng Việt cho từng tiêu chí (khoảng 2-4 câu phân tích điểm mạnh, điểm yếu và cách cải thiện).
                4. Tìm các lỗi ngữ pháp, từ vựng, diễn đạt cụ thể trong bài làm của học viên và đưa vào danh sách inlineErrors (kèm giải thích bằng tiếng Việt).
                5. Viết lại bài mẫu cải thiện đạt band 8.0+ cho chủ đề này.
                6. BẮT BUỘC gọi công cụ 'submit_ielts_evaluation' để trả về kết quả theo đúng cấu trúc yêu cầu.
                """;
    }

    private String buildUserPromptText(WritingPrompt prompt, String essay) {
        StringBuilder sb = new StringBuilder();
        sb.append("=== ĐỀ BÀI IELTS WRITING ===\n");
        sb.append("Loại bài: ").append(prompt.getTaskNumber()).append("\n");
        if (prompt.getType() != null) {
            sb.append("Dạng bài: ").append(prompt.getType()).append("\n");
        }
        sb.append("Tiêu đề: ").append(prompt.getTitle()).append("\n");
        sb.append("Nội dung yêu cầu đề bài:\n").append(prompt.getContent()).append("\n\n");
        sb.append("=== BÀI LÀM CỦA HỌC VIÊN ===\n");
        sb.append(essay).append("\n\n");
        sb.append("Hãy phân tích kỹ bài làm và gọi tool 'submit_ielts_evaluation' để hoàn thành việc chấm bài.");
        return sb.toString();
    }

    private Map<String, Object> buildEvaluationToolDefinition() {
        Map<String, Object> tool = new HashMap<>();
        tool.put("name", "submit_ielts_evaluation");
        tool.put("description", "Gửi kết quả chấm điểm chi tiết bài thi IELTS Writing");

        Map<String, Object> inputSchema = new HashMap<>();
        inputSchema.put("type", "object");

        Map<String, Object> properties = new HashMap<>();
        properties.put("taskResponseScore", Map.of("type", "number", "description", "Điểm Task Achievement (Task 1) hoặc Task Response (Task 2) từ 0.0 đến 9.0"));
        properties.put("coherenceScore", Map.of("type", "number", "description", "Điểm Coherence and Cohesion từ 0.0 đến 9.0"));
        properties.put("lexicalScore", Map.of("type", "number", "description", "Điểm Lexical Resource từ 0.0 đến 9.0"));
        properties.put("grammarScore", Map.of("type", "number", "description", "Điểm Grammatical Range and Accuracy từ 0.0 đến 9.0"));
        properties.put("overallBand", Map.of("type", "number", "description", "Điểm Overall Band"));

        properties.put("taskResponseFeedback", Map.of("type", "string", "description", "Nhận xét chi tiết bằng tiếng Việt về Task Achievement/Response"));
        properties.put("coherenceFeedback", Map.of("type", "string", "description", "Nhận xét chi tiết bằng tiếng Việt về Coherence and Cohesion"));
        properties.put("lexicalFeedback", Map.of("type", "string", "description", "Nhận xét chi tiết bằng tiếng Việt về Lexical Resource"));
        properties.put("grammarFeedback", Map.of("type", "string", "description", "Nhận xét chi tiết bằng tiếng Việt về Grammatical Range and Accuracy"));

        Map<String, Object> inlineErrorItem = new HashMap<>();
        inlineErrorItem.put("type", "object");
        inlineErrorItem.put("properties", Map.of(
                "original", Map.of("type", "string", "description", "Từ hoặc cụm từ bị lỗi trong bài viết"),
                "replacement", Map.of("type", "string", "description", "Phương án sửa lại đúng"),
                "type", Map.of("type", "string", "description", "Loại lỗi: GRAMMAR, VOCABULARY, PUNCTUATION, STYLE, COHESION"),
                "explanation", Map.of("type", "string", "description", "Giải thích ngắn gọn bằng tiếng Việt vì sao sai và cách dùng đúng")
        ));
        inlineErrorItem.put("required", List.of("original", "replacement", "type", "explanation"));

        properties.put("inlineErrors", Map.of(
                "type", "array",
                "description", "Danh sách các lỗi sai tìm thấy trong bài học viên",
                "items", inlineErrorItem
        ));

        properties.put("improvedSample", Map.of("type", "string", "description", "Bài viết mẫu hoàn chỉnh đạt band 8.0+ cho đề bài này"));

        inputSchema.put("properties", properties);
        inputSchema.put("required", List.of(
                "taskResponseScore", "coherenceScore", "lexicalScore", "grammarScore",
                "overallBand", "taskResponseFeedback", "coherenceFeedback",
                "lexicalFeedback", "grammarFeedback", "inlineErrors", "improvedSample"
        ));

        tool.put("input_schema", inputSchema);
        return tool;
    }

    private ImageData loadImageData(String imageUrl) {
        if (imageUrl == null || imageUrl.isBlank()) {
            return null;
        }
        try {
            byte[] bytes;
            String mediaType = "image/jpeg";
            String lower = imageUrl.toLowerCase();
            if (lower.endsWith(".png")) {
                mediaType = "image/png";
            } else if (lower.endsWith(".webp")) {
                mediaType = "image/webp";
            } else if (lower.endsWith(".gif")) {
                mediaType = "image/gif";
            }

            if (imageUrl.startsWith("http://") || imageUrl.startsWith("https://")) {
                HttpClient client = HttpClient.newBuilder()
                        .connectTimeout(Duration.ofSeconds(10))
                        .build();
                HttpRequest request = HttpRequest.newBuilder()
                        .uri(URI.create(imageUrl))
                        .timeout(Duration.ofSeconds(15))
                        .GET()
                        .build();
                HttpResponse<byte[]> response = client.send(request, HttpResponse.BodyHandlers.ofByteArray());
                if (response.statusCode() == 200) {
                    bytes = response.body();
                } else {
                    log.warn("Không thể tải ảnh từ URL: {}. HTTP code: {}", imageUrl, response.statusCode());
                    return null;
                }
            } else {
                Path path = Paths.get(imageUrl);
                if (Files.exists(path)) {
                    bytes = Files.readAllBytes(path);
                } else {
                    log.warn("Không tìm thấy file ảnh tại đường dẫn cục bộ: {}", imageUrl);
                    return null;
                }
            }

            String base64 = Base64.getEncoder().encodeToString(bytes);
            return new ImageData(mediaType, base64);
        } catch (Exception e) {
            log.warn("Lỗi khi chuẩn bị ảnh cho Claude Vision: {}", e.getMessage());
            return null;
        }
    }

    private record ImageData(String mediaType, String base64Data) {}
}
