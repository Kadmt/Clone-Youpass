package com.youpass.backend.enums;

import lombok.Getter;
import lombok.RequiredArgsConstructor;

@Getter
@RequiredArgsConstructor
public enum ReadingQuestionType {
    DIAGRAM_LABEL_COMPLETION("Hoàn thành nhãn dán biểu đồ"),
    IDENTIFYING_INFORMATION("Câu hỏi xác định thông tin"),
    MATCHING_FEATURES("Nối nội dung"),
    MATCHING_HEADINGS("Nối tiêu đề"),
    MATCHING_INFORMATION("Nối thông tin"),
    MATCHING_SENTENCE_ENDINGS("Kết hợp các vế câu"),
    MULTIPLE_CHOICE("Câu hỏi trắc nghiệm"),
    SENTENCE_COMPLETION("Hoàn thành câu"),
    SHORT_ANSWER("Dạng câu hỏi với câu trả lời ngắn"),
    UNKNOWN("Chưa nhận diện");

    private final String displayName;

    public static ReadingQuestionType fromString(String text) {
        if (text == null || text.isBlank()) {
            return UNKNOWN;
        }
        for (ReadingQuestionType type : ReadingQuestionType.values()) {
            if (type.name().equalsIgnoreCase(text.trim()) ||
                type.displayName.equalsIgnoreCase(text.trim())) {
                return type;
            }
        }
        return UNKNOWN;
    }
}
