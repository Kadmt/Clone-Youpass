package com.youpass.backend.service.reading;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.youpass.backend.dto.reading.upload.*;
import com.youpass.backend.enums.ReadingQuestionType;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;

import java.util.List;

@Service
@RequiredArgsConstructor
@Slf4j
public class ReadingValidationService {

    private final ObjectMapper objectMapper;

    /**
     * Kiểm tra và chuẩn hóa toàn bộ đề thi trong ReadingUploadPreviewDto,
     * tự động gắn cờ cảnh báo needsAdminReview và đếm validCount, warningCount.
     */
    public ReadingUploadPreviewDto validateAndEnrich(ReadingUploadPreviewDto preview) {
        if (preview == null || preview.getPassages() == null) {
            return preview;
        }

        int totalQuestions = 0;
        int validCount = 0;
        int warningCount = 0;

        for (PassagePreviewDto passage : preview.getPassages()) {
            if (passage.getQuestionGroups() == null) {
                continue;
            }

            for (QuestionGroupPreviewDto group : passage.getQuestionGroups()) {
                if (group.getQuestions() == null) {
                    continue;
                }

                for (QuestionPreviewDto question : group.getQuestions()) {
                    totalQuestions++;
                    validateQuestion(question, group);

                    if (Boolean.TRUE.equals(question.getNeedsAdminReview())) {
                        warningCount++;
                    } else {
                        validCount++;
                    }
                }
            }
        }

        preview.setTotalQuestions(totalQuestions);
        preview.setValidCount(validCount);
        preview.setWarningCount(warningCount);

        log.info("Validated Reading Preview: Total={}, Valid={}, Warnings={}", 
                totalQuestions, validCount, warningCount);
        return preview;
    }

    private void validateQuestion(QuestionPreviewDto q, QuestionGroupPreviewDto group) {
        StringBuilder warning = new StringBuilder();
        boolean needsReview = false;

        // 1. Kiểm tra loại câu hỏi
        if (q.getQuestionType() == null || q.getQuestionType() == ReadingQuestionType.UNKNOWN) {
            needsReview = true;
            warning.append("⚠️ AI chưa nhận diện được dạng bài cho câu hỏi này.");
        }

        // 2. Kiểm tra đáp án đúng
        AnswerPreviewDto answer = q.getAnswer();
        if (answer == null || answer.getAnswerKey() == null || answer.getAnswerKey().isBlank()) {
            needsReview = true;
            if (!warning.isEmpty()) warning.append(" | ");
            warning.append("⚠️ Thiếu đáp án đúng. Vui lòng điền đáp án.");
        } else {
            // Chuẩn hóa normalizedAnswer
            String key = answer.getAnswerKey().trim();
            if (q.getQuestionType() == ReadingQuestionType.IDENTIFYING_INFORMATION ||
                q.getQuestionType() == ReadingQuestionType.MULTIPLE_CHOICE) {
                answer.setNormalizedAnswer(key.toUpperCase());
            } else {
                answer.setNormalizedAnswer(key.toLowerCase());
            }
        }

        // 3. Kiểm tra trắc nghiệm (MULTIPLE_CHOICE)
        if (q.getQuestionType() == ReadingQuestionType.MULTIPLE_CHOICE) {
            if (q.getOptionsJson() == null || q.getOptionsJson().isBlank()) {
                needsReview = true;
                if (!warning.isEmpty()) warning.append(" | ");
                warning.append("⚠️ Thiếu danh sách lựa chọn A, B, C, D.");
            }
        }

        // 4. Kiểm tra nội dung câu hỏi
        if (q.getQuestionText() == null || q.getQuestionText().isBlank()) {
            needsReview = true;
            if (!warning.isEmpty()) warning.append(" | ");
            warning.append("⚠️ Nội dung câu hỏi đang bị trống.");
        }

        q.setNeedsAdminReview(needsReview);
        q.setWarningMessage(warning.isEmpty() ? null : warning.toString());
    }
}
