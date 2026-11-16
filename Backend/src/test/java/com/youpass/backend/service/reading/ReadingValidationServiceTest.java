package com.youpass.backend.service.reading;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.youpass.backend.dto.reading.upload.*;
import com.youpass.backend.enums.ReadingQuestionType;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

class ReadingValidationServiceTest {

    private ReadingValidationService validationService;

    @BeforeEach
    void setUp() {
        validationService = new ReadingValidationService();
    }

    @Test
    @DisplayName("Câu hỏi hợp lệ có đủ type và answerKey thì needsAdminReview phải là false")
    void testValidQuestion_NeedsAdminReviewFalse() {
        QuestionPreviewDto validQuestion = QuestionPreviewDto.builder()
                .questionNumber(1)
                .questionText("Does urban farming reduce water usage?")
                .questionType(ReadingQuestionType.IDENTIFYING_INFORMATION)
                .optionsJson("[\"TRUE\", \"FALSE\", \"NOT GIVEN\"]")
                .answer(AnswerPreviewDto.builder()
                        .answerKey("TRUE")
                        .explanation("Paragraph 2 explicitly confirms water reduction.")
                        .quoteInPassage("It reduces water usage by 70%.")
                        .build())
                .build();

        QuestionGroupPreviewDto group = QuestionGroupPreviewDto.builder()
                .orderIndex(1)
                .groupType(ReadingQuestionType.IDENTIFYING_INFORMATION)
                .instruction("Write TRUE, FALSE or NOT GIVEN")
                .questions(new ArrayList<>(List.of(validQuestion)))
                .build();

        PassagePreviewDto passage = PassagePreviewDto.builder()
                .orderIndex(1)
                .title("Passage 1")
                .content("Passage content...")
                .questionGroups(new ArrayList<>(List.of(group)))
                .build();

        ReadingUploadPreviewDto preview = ReadingUploadPreviewDto.builder()
                .testTitle("Test 1")
                .passages(new ArrayList<>(List.of(passage)))
                .build();

        ReadingUploadPreviewDto result = validationService.validateAndEnrich(preview);

        assertEquals(1, result.getTotalQuestions());
        assertEquals(1, result.getValidCount());
        assertEquals(0, result.getWarningCount());
        assertFalse(result.getPassages().get(0).getQuestionGroups().get(0).getQuestions().get(0).getNeedsAdminReview());
        assertNull(result.getPassages().get(0).getQuestionGroups().get(0).getQuestions().get(0).getWarningMessage());
    }

    @Test
    @DisplayName("Câu hỏi thiếu đáp án hoặc dạng UNKNOWN phải tự động kích hoạt needsAdminReview = true kèm warningMessage")
    void testMissingAnswerAndUnknownType_NeedsAdminReviewTrue() {
        QuestionPreviewDto questionMissingAnswer = QuestionPreviewDto.builder()
                .questionNumber(2)
                .questionText("Commercial vertical farms require artificial lighting.")
                .questionType(ReadingQuestionType.UNKNOWN)
                .answer(null)
                .build();

        QuestionGroupPreviewDto group = QuestionGroupPreviewDto.builder()
                .orderIndex(1)
                .groupType(ReadingQuestionType.UNKNOWN)
                .instruction("Unknown")
                .questions(new ArrayList<>(List.of(questionMissingAnswer)))
                .build();

        PassagePreviewDto passage = PassagePreviewDto.builder()
                .orderIndex(1)
                .title("Passage 1")
                .content("Content...")
                .questionGroups(new ArrayList<>(List.of(group)))
                .build();

        ReadingUploadPreviewDto preview = ReadingUploadPreviewDto.builder()
                .testTitle("Test 2")
                .passages(new ArrayList<>(List.of(passage)))
                .build();

        ReadingUploadPreviewDto result = validationService.validateAndEnrich(preview);

        assertEquals(1, result.getTotalQuestions());
        assertEquals(0, result.getValidCount());
        assertEquals(0, result.getWarningCount());
        assertEquals(1, result.getErrorCount());

        QuestionPreviewDto checked = result.getPassages().get(0).getQuestionGroups().get(0).getQuestions().get(0);
        assertTrue(checked.getNeedsAdminReview());
        assertNotNull(checked.getWarningMessage());
        assertTrue(checked.getWarningMessage().contains("AI chưa nhận diện được"));
        assertTrue(checked.getWarningMessage().contains("Thiếu đáp án đúng"));
    }
}
