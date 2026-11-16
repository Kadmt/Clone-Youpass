package com.youpass.backend.service.listening;

import com.youpass.backend.dto.listening.upload.*;
import com.youpass.backend.enums.ListeningQuestionType;
import com.youpass.backend.enums.SeverityLevel;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

class ListeningValidationServiceTest {
    private final ListeningValidationService service = new ListeningValidationService();

    @Test
    void reportsIndividualErrorsWithExactPathsAndRecomputesAfterEdits() {
        QuestionPreviewDto question = QuestionPreviewDto.builder()
                .questionNumber(1).questionType(ListeningQuestionType.MULTIPLE_CHOICE).needsAdminReview(true).build();
        ListeningUploadPreviewDto preview = preview(QuestionGroupPreviewDto.builder()
                .groupType(ListeningQuestionType.MULTIPLE_CHOICE).questions(List.of(question)).build());

        service.validateAndEnrich(preview);
        assertEquals(List.of("ANSWER_MISSING", "OPTIONS_MISSING", "QUESTION_TEXT_MISSING"),
                preview.getIssues().stream().map(ValidationIssueDto::getCode).toList());
        assertEquals(List.of("answer.answerKey", "optionsJson", "questionText"),
                preview.getIssues().stream().map(i -> i.getFieldPath()
                        .replace("tracks[0].questionGroups[0].questions[0].", "")).toList());
        assertTrue(preview.getIssues().stream().allMatch(i -> i.getSeverity() == SeverityLevel.ERROR));
        assertEquals(1, preview.getErrorCount());
        assertEquals(0, preview.getValidCount());
        assertEquals(0, preview.getWarningCount());

        question.setQuestionText("Choose an answer");
        question.setOptionsJson("{\"A\":\"First option\"}");
        question.setAnswer(AnswerPreviewDto.builder().answerKey(" a ").build());
        service.validateAndEnrich(preview);
        assertTrue(preview.getIssues().isEmpty());
        assertEquals(0, preview.getErrorCount());
        assertEquals(1, preview.getValidCount());
        assertEquals("A", question.getAnswer().getNormalizedAnswer());
        assertTrue(question.getNeedsAdminReview(), "Review flag must not be overwritten by validation");
        assertEquals(0, preview.getTranscript_count());
    }

    @Test
    void missingImageIsReportedOnceOnGroupAndAffectsEveryQuestion() {
        QuestionPreviewDto first = validQuestion();
        first.setNeedsAdminReview(false);
        QuestionPreviewDto second = validQuestion();
        second.setQuestionNumber(2);
        ListeningUploadPreviewDto preview = preview(QuestionGroupPreviewDto.builder()
                .groupType(ListeningQuestionType.MAP_PLAN_LABELLING)
                .imageUrl(" ").questions(List.of(first, second)).build());

        service.validateAndEnrich(preview);
        assertEquals(1, preview.getIssues().size());
        assertEquals("IMAGE_MISSING", preview.getIssues().getFirst().getCode());
        assertEquals("tracks[0].questionGroups[0].imageUrl", preview.getIssues().getFirst().getFieldPath());
        assertEquals(2, preview.getErrorCount());
        assertEquals(0, preview.getValidCount());
        assertFalse(first.getNeedsAdminReview());
    }

    @Test
    void unknownTypeAndBlankAnswerClearStaleNormalization() {
        QuestionPreviewDto question = validQuestion();
        question.setQuestionType(ListeningQuestionType.UNKNOWN);
        question.getAnswer().setAnswerKey(" ");
        question.getAnswer().setNormalizedAnswer("old");
        ListeningUploadPreviewDto preview = preview(QuestionGroupPreviewDto.builder()
                .groupType(ListeningQuestionType.MAP_PLAN_LABELLING).imageUrl("map.png")
                .questions(List.of(question)).build());
        service.validateAndEnrich(preview);
        assertEquals(List.of("QUESTION_TYPE_UNKNOWN", "ANSWER_MISSING"),
                preview.getIssues().stream().map(ValidationIssueDto::getCode).toList());
        assertNull(question.getAnswer().getNormalizedAnswer());
        preview.setTracks(null);
        service.validateAndEnrich(preview);
        assertEquals("COLLECTION_EMPTY", preview.getIssues().getFirst().getCode());
        assertEquals(0, preview.getTotalQuestions());
        assertEquals(0, preview.getErrorCount());
    }

    private QuestionPreviewDto validQuestion() {
        return QuestionPreviewDto.builder().questionNumber(1).questionText("Location")
                .questionType(ListeningQuestionType.MAP_PLAN_LABELLING)
                .answer(AnswerPreviewDto.builder().answerKey("A").build()).build();
    }

    private ListeningUploadPreviewDto preview(QuestionGroupPreviewDto group) {
        return ListeningUploadPreviewDto.builder().tracks(List.of(ListeningTrackPreviewDto.builder()
                .questionGroups(List.of(group)).build())).build();
    }
}
