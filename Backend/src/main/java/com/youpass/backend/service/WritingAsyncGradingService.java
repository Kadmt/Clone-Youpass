package com.youpass.backend.service;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.youpass.backend.dto.response.writing.ClaudeEvaluationResult;
import com.youpass.backend.dto.response.writing.WritingFeedbackJsonPayload;
import com.youpass.backend.entity.Submission;
import com.youpass.backend.entity.WritingFeedback;
import com.youpass.backend.entity.WritingPrompt;
import com.youpass.backend.enums.SubmissionStatus;
import com.youpass.backend.repository.SubmissionRepository;
import com.youpass.backend.repository.writing.WritingFeedBackRepository;
import com.youpass.backend.repository.writing.WritingPromptRepository;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.scheduling.annotation.Async;
import org.springframework.stereotype.Service;


// tách service riêng với Writing Service để tránh Self-call Trap --> tránh @Async bị vô hiệu hóa
@Service
@RequiredArgsConstructor
@Slf4j
public class WritingAsyncGradingService {

    private final SubmissionRepository submissionRepository;
    private final WritingPromptRepository writingPromptRepository;
    private final WritingFeedBackRepository writingFeedBackRepository;
    private final ClaudeAiService claudeAiService;
    private final ObjectMapper objectMapper;

    @Async("aiGradingExecutor")
    public void gradeSubmissionAsync(Long submissionId) {
        log.info("Bắt đầu tiến trình chấm bài ngầm cho submission ID: {}", submissionId);

        Submission submission = submissionRepository.findById(submissionId).orElse(null);
        if (submission == null) {
            log.error("Không tìm thấy submission ID: {} để chấm bài", submissionId);
            return;
        }

        try {
            WritingPrompt prompt = writingPromptRepository.findById(submission.getReferenceId()).orElse(null);
            if (prompt == null) {
                log.error("Không tìm thấy đề bài WritingPrompt ID: {} cho submission: {}", submission.getReferenceId(), submissionId);
                submission.setStatus(SubmissionStatus.FAILED);
                submissionRepository.save(submission);
                return;
            }

            // Gọi Claude 3.5 Sonnet & Claude Vision để chấm bài
            ClaudeEvaluationResult evaluation = claudeAiService.evaluateWriting(prompt, submission.getAnswerData());

            // Đếm số từ bài viết
            int wordCount = countWords(submission.getAnswerData());

            // Đóng gói payload lưu vào cột errorsJson
            WritingFeedbackJsonPayload payload = WritingFeedbackJsonPayload.builder()
                    .taskResponseFeedback(evaluation.getTaskResponseFeedback())
                    .coherenceFeedback(evaluation.getCoherenceFeedback())
                    .lexicalFeedback(evaluation.getLexicalFeedback())
                    .grammarFeedback(evaluation.getGrammarFeedback())
                    .inlineErrors(evaluation.getInlineErrors())
                    .improvedSample(evaluation.getImprovedSample())
                    .wordCount(wordCount)
                    .build();

            String errorsJson = objectMapper.writeValueAsString(payload);

            // Tìm feedback cũ nếu có (re-grade) hoặc tạo mới
            WritingFeedback feedback = writingFeedBackRepository.findBySubmissionId(submissionId)
                    .orElseGet(WritingFeedback::new);

            feedback.setSubmission(submission);
            feedback.setTaskResponseScore(evaluation.getTaskResponseScore());
            feedback.setCoherenceScore(evaluation.getCoherenceScore());
            feedback.setLexicalScore(evaluation.getLexicalScore());
            feedback.setGrammarScore(evaluation.getGrammarScore());
            feedback.setOverallBand(evaluation.getOverallBand());
            feedback.setErrorsJson(errorsJson);

            writingFeedBackRepository.save(feedback);

            // Cập nhật trạng thái và điểm tổng cho Submission
            if (evaluation.getOverallBand() != null) {
                submission.setScore((int) Math.round(evaluation.getOverallBand() * 10)); // Ví dụ: 6.5 -> 65
            }
            submission.setStatus(SubmissionStatus.COMPLETED);
            submissionRepository.save(submission);

            log.info("Chấm bài hoàn tất thành công cho submission ID: {}. Overall band: {}", submissionId, evaluation.getOverallBand());
        } catch (Exception e) {
            log.error("Lỗi xảy ra trong quá trình chấm bài bất đồng bộ cho submission ID {}: {}", submissionId, e.getMessage(), e);
            try {
                submission.setStatus(SubmissionStatus.FAILED);
                submissionRepository.save(submission);
            } catch (Exception dbEx) {
                log.error("Không thể cập nhật trạng thái FAILED cho submission ID {}: {}", submissionId, dbEx.getMessage());
            }
        }
    }

    private int countWords(String text) {
        if (text == null || text.isBlank()) {
            return 0;
        }
        return text.trim().split("\\s+").length;
    }
}
