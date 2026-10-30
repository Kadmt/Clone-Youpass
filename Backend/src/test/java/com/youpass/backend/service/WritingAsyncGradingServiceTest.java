package com.youpass.backend.service;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.youpass.backend.dto.response.writing.WritingEvaluationResult;
import com.youpass.backend.dto.response.writing.InlineErrorDto;
import com.youpass.backend.entity.Submission;
import com.youpass.backend.entity.WritingFeedback;
import com.youpass.backend.entity.WritingPrompt;
import com.youpass.backend.enums.SubmissionStatus;
import com.youpass.backend.enums.WritingTaskNumber;
import com.youpass.backend.repository.SubmissionRepository;
import com.youpass.backend.repository.writing.WritingFeedBackRepository;
import com.youpass.backend.repository.writing.WritingPromptRepository;
import com.youpass.backend.service.writing.WritingAiService;
import com.youpass.backend.service.writing.WritingAsyncGradingService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.Spy;
import org.mockito.junit.jupiter.MockitoExtension;

import java.io.IOException;
import java.util.List;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
class WritingAsyncGradingServiceTest {

    @Mock
    private SubmissionRepository submissionRepository;

    @Mock
    private WritingPromptRepository writingPromptRepository;

    @Mock
    private WritingFeedBackRepository writingFeedBackRepository;

    @Mock
    private WritingAiService googleAiService;

    @Spy
    private ObjectMapper objectMapper = new ObjectMapper();

    @InjectMocks
    private WritingAsyncGradingService writingAsyncGradingService;

    private Submission submission;
    private WritingPrompt prompt;

    @BeforeEach
    void setUp() {
        submission = new Submission();
        submission.setId(1L);
        submission.setReferenceId(10L);
        submission.setStatus(SubmissionStatus.PROCESSING);
        submission.setAnswerData("In modern society, education plays an indispensable role in individual growth and societal prosperity.");

        prompt = new WritingPrompt();
        prompt.setId(10L);
        prompt.setTitle("Education in modern society");
        prompt.setTaskNumber(WritingTaskNumber.TASK2);
    }

    @Test
    void gradeSubmissionAsync_Success() throws IOException {
        when(submissionRepository.findById(1L)).thenReturn(Optional.of(submission));
        when(writingPromptRepository.findById(10L)).thenReturn(Optional.of(prompt));
        when(writingFeedBackRepository.findBySubmissionId(1L)).thenReturn(Optional.empty());

        WritingEvaluationResult result = WritingEvaluationResult.builder()
                .taskResponseScore(7.0)
                .coherenceScore(6.5)
                .lexicalScore(6.5)
                .grammarScore(6.0)
                .overallBand(6.5)
                .taskResponseFeedback("Good response")
                .coherenceFeedback("Well structured")
                .lexicalFeedback("Good vocabulary")
                .grammarFeedback("Few errors")
                .inlineErrors(List.of(new InlineErrorDto("in individual", "for individual", "GRAMMAR", "Use for here")))
                .improvedSample("Band 8.0 sample essay...")
                .build();

        when(googleAiService.evaluateWriting(prompt, submission.getAnswerData())).thenReturn(result);

        writingAsyncGradingService.gradeSubmissionAsync(1L);

        // Verify feedback saved
        ArgumentCaptor<WritingFeedback> feedbackCaptor = ArgumentCaptor.forClass(WritingFeedback.class);
        verify(writingFeedBackRepository).save(feedbackCaptor.capture());
        WritingFeedback savedFeedback = feedbackCaptor.getValue();
        assertEquals(7.0, savedFeedback.getTaskResponseScore());
        assertEquals(6.5, savedFeedback.getOverallBand());
        assertNotNull(savedFeedback.getErrorsJson());

        // Verify submission completed
        ArgumentCaptor<Submission> submissionCaptor = ArgumentCaptor.forClass(Submission.class);
        verify(submissionRepository).save(submissionCaptor.capture());
        Submission savedSubmission = submissionCaptor.getValue();
        assertEquals(SubmissionStatus.COMPLETED, savedSubmission.getStatus());
        assertEquals(65, savedSubmission.getScore());
    }

    @Test
    void gradeSubmissionAsync_HandlesException_SetsStatusFailed() throws IOException {
        when(submissionRepository.findById(1L)).thenReturn(Optional.of(submission));
        when(writingPromptRepository.findById(10L)).thenReturn(Optional.of(prompt));
        when(googleAiService.evaluateWriting(any(), any())).thenThrow(new RuntimeException("API Connection timeout"));

        writingAsyncGradingService.gradeSubmissionAsync(1L);

        ArgumentCaptor<Submission> submissionCaptor = ArgumentCaptor.forClass(Submission.class);
        verify(submissionRepository).save(submissionCaptor.capture());
        assertEquals(SubmissionStatus.FAILED, submissionCaptor.getValue().getStatus());
    }
}
