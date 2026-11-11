package com.youpass.backend.enums;

import lombok.Getter;
import lombok.RequiredArgsConstructor;

@Getter
@RequiredArgsConstructor
public enum ListeningQuestionType {
    DIAGRAM_LABEL_COMPLETION("Hoàn thành nhãn dán biểu đồ"),
    FLOW_CHART_COMPLETION("Hoàn thành lưu đồ"),
    FORM_COMPLETION("Hoàn thành biểu mẫu"),
    MAP_PLAN_LABELLING("Dán nhãn bản đồ/sơ đồ"),
    MATCHING("Nối thông tin"),
    MULTIPLE_CHOICE("Câu hỏi trắc nghiệm"),
    NOTE_COMPLETION("Hoàn thành ghi chú"),
    SENTENCE_COMPLETION("Hoàn thành câu"),
    SHORT_ANSWER("Dạng câu hỏi với câu trả lời ngắn"),
    SUMMARY_COMPLETION("Hoàn thành bản tóm tắt"),
    TABLE_COMPLETION("Hoàn thành bảng"),
    UNKNOWN("Chưa nhận diện");

    private final String displayName;

    public static ListeningQuestionType fromString(String text) {
        if (text == null || text.isBlank()) {
            return UNKNOWN;
        }
        for (ListeningQuestionType type : ListeningQuestionType.values()) {
            if (type.name().equalsIgnoreCase(text.trim()) ||
                    type.displayName.equalsIgnoreCase(text.trim())) {
                return type;
            }
        }
        return UNKNOWN;
    }
}