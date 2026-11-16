package com.youpass.backend.service.listening;

import com.youpass.backend.dto.listening.upload.*;
import com.youpass.backend.enums.ListeningQuestionType;
import com.youpass.backend.enums.SeverityLevel;
import org.junit.jupiter.api.Test;
import java.util.*;
import static org.junit.jupiter.api.Assertions.*;
import static com.youpass.backend.service.validation.UploadValidationSupport.hasErrors;

class ListeningValidationEdgeTest {
    private final ListeningValidationService service = new ListeningValidationService();
    private QuestionPreviewDto question(int n) {
        return QuestionPreviewDto.builder().questionNumber(n).questionText("Question")
                .questionType(ListeningQuestionType.MULTIPLE_CHOICE).optionsJson("{\"A\":\"First\",\"B\":\"Second\"}")
                .answer(AnswerPreviewDto.builder().answerKey(" a ").normalizedAnswer("tampered").build()).build();
    }
    private ListeningUploadPreviewDto preview(QuestionPreviewDto... qs) {
        return ListeningUploadPreviewDto.builder().tracks(new ArrayList<>(List.of(
                ListeningTrackPreviewDto.builder().
                questionGroups(new ArrayList<>(List.of(QuestionGroupPreviewDto.builder()
                .groupType(ListeningQuestionType.MULTIPLE_CHOICE).questions(new ArrayList<>(Arrays.asList(qs)))
                .build()))).build()))).build();
    }
    @Test void emptyAndNullPreviewProduceStructuralErrors() {
        var result = service.validateAndEnrich(null);
        assertTrue(hasErrors(result.getIssues()));
        assertEquals(0, result.getTotalQuestions());
        assertEquals(0, result.getErrorCount());
    }
    @Test void nullElementsAtEveryLevelAreReportedWithoutThrowing() {
        var p = preview(question(1), null);
        p.getTracks().add(null);
        p.getTracks().getFirst().getQuestionGroups().add(null);
        service.validateAndEnrich(p);
        assertEquals(3, p.getIssues().stream().filter(i -> i.getCode().equals("ELEMENT_NULL")).count());
        assertEquals(1, p.getTotalQuestions());
    }
    @Test void duplicateAndInvalidNumbersAndOrdersAreErrors() {
        var p = preview(question(1), question(1), question(0));
        p.getTracks().add(ListeningTrackPreviewDto.builder().orderIndex(1).
                questionGroups(p.getTracks().getFirst().getQuestionGroups()).build());
        service.validateAndEnrich(p);
        assertTrue(p.getIssues().stream().anyMatch(i -> i.getCode().equals("NUMBER_DUPLICATE")));
        assertTrue(p.getIssues().stream().anyMatch(i -> i.getCode().equals("NUMBER_INVALID")));
        assertTrue(hasErrors(p.getIssues()));
    }
    @Test void malformedOptionsAndUnknownLabelAreRejectedAndEditsClearOldErrors() {
        var q = question(1); var p = preview(q);
        for (String raw : List.of("{", "[]", "{}", "{\"A\":\"\"}", "{\"A\":null}")) {
            q.setOptionsJson(raw); service.validateAndEnrich(p);
            assertTrue(p.getIssues().stream().anyMatch(i -> i.getCode().equals("OPTIONS_INVALID")));
        }
        q.setOptionsJson("{\"A\":\"First\"}"); q.getAnswer().setAnswerKey("Z");
        service.validateAndEnrich(p);
        assertTrue(p.getIssues().stream().anyMatch(i -> i.getCode().equals("ANSWER_NOT_IN_OPTIONS")));
        q.getAnswer().setAnswerKey(" a "); service.validateAndEnrich(p);
        assertTrue(p.getIssues().isEmpty());
        assertEquals("A", q.getAnswer().getNormalizedAnswer());
        assertEquals(1, p.getValidCount());
        q.getAnswer().setAnswerKey(" "); service.validateAndEnrich(p);
        assertNull(q.getAnswer().getNormalizedAnswer());
    }
    @Test void multipleAnswerVariantsRequireReviewWithoutBlocking() {
        var q = question(1); q.getAnswer().setAnswerKey("A / B");
        var p = preview(q); service.validateAndEnrich(p);
        assertFalse(hasErrors(p.getIssues()));
        assertEquals(SeverityLevel.WARNING, p.getIssues().getFirst().getSeverity());
        assertEquals(1, p.getWarningCount());
    }
    @Test void missingImageWithoutQuestionsStillBlocks() {
        var p = preview();
        p.getTracks().getFirst().getQuestionGroups().getFirst()
                .setGroupType(ListeningQuestionType.DIAGRAM_LABEL_COMPLETION);
        service.validateAndEnrich(p);
        assertEquals(0, p.getErrorCount());
        assertTrue(p.getIssues().stream().anyMatch(i -> i.getCode().equals("IMAGE_MISSING")));
        assertTrue(hasErrors(p.getIssues()));
    }
    @Test void typeMismatchAndMissingParentContentAreReported() {
        var q = question(1); q.setQuestionType(ListeningQuestionType.SHORT_ANSWER);
        var p = preview(q); 
        service.validateAndEnrich(p);
        assertTrue(p.getIssues().stream().anyMatch(i -> i.getCode().equals("QUESTION_TYPE_MISMATCH")));
        assertEquals(1, p.getErrorCount());
    }
}

