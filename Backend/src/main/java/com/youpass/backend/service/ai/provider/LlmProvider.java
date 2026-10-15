package com.youpass.backend.service.ai.provider;

import java.util.Map;

public interface LlmProvider {
    /**
     * Tên nhận diện của AI Provider (ví dụ: "claude", "gemini", "openai")
     */
    String getProviderName();

    /**
     * Gửi yêu cầu trích xuất dữ liệu có cấu trúc (Structured Output) theo JSON Schema
     * Bất kể model nào xử lý, kết quả đều được deserialize về Java DTO chuẩn responseType
     *
     * @param systemPrompt Chỉ dẫn hệ thống
     * @param userPrompt Nội dung yêu cầu phân tích
     * @param toolOrSchemaName Tên định danh của Tool/Schema
     * @param jsonSchema Schema JSON mô tả cấu trúc dữ liệu cần trích xuất
     * @param responseType Class Java tương ứng cần chuyển đổi kết quả
     * @return Đối tượng kiểu T đã được parse hoàn chỉnh
     */
    <T> T generateStructuredOutput(
            String systemPrompt,
            String userPrompt,
            String toolOrSchemaName,
            Map<String, Object> jsonSchema,
            Class<T> responseType
    );
}
