package com.youpass.backend.service.writing;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.youpass.backend.dto.response.writing.WritingEvaluationResult;
import com.youpass.backend.dto.response.writing.WritingFeedbackJsonPayload;
import com.youpass.backend.entity.Submission;
import com.youpass.backend.entity.WritingFeedback;
import com.youpass.backend.entity.WritingPrompt;
import com.youpass.backend.repository.SubmissionRepository;
import com.youpass.backend.repository.writing.WritingPromptRepository;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;

import org.springframework.stereotype.Service;



@Service
@RequiredArgsConstructor
@Slf4j
public class WritingAsyncGradingService {

    private final SubmissionRepository submissionRepository;
    private final WritingPromptRepository writingPromptRepository;
    private final WritingGradingQueue queue;
    private final WritingAiService writingAiService;
    private final ObjectMapper objectMapper;

    public void grade(WritingGradingQueue.Claim claim) {
        long submissionId = claim.submissionId();
        log.info("Bắt đầu tiến trình chấm bài ngầm cho submission ID: {}", submissionId);

        Submission submission = submissionRepository.findById(submissionId).orElse(null);
        if (submission == null) {
            log.error("Không tìm thấy submission ID: {} để chấm bài", submissionId);
            return;
        }

        WritingFeedback feedback;
        try {
            WritingPrompt prompt = writingPromptRepository.findById(submission.getReferenceId()).orElse(null);
            if (prompt == null) {
                log.error("Không tìm thấy đề bài WritingPrompt ID: {} cho submission: {}", submission.getReferenceId(), submissionId);
                throw new IllegalStateException("Thiếu đề bài Writing.");
            }

            // Gọi gemini chấm bài
            WritingEvaluationResult evaluation = writingAiService.evaluateWriting(prompt, submission.getAnswerData());
            double overallBanScore = calculateOverallBand(submissionId, evaluation.getTaskResponseScore(), evaluation.getCoherenceScore(), evaluation.getLexicalScore(), evaluation.getGrammarScore());

            // Tự tính điểm không để AI tính
            evaluation.setOverallBand(overallBanScore);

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

            feedback = new WritingFeedback();

            feedback.setSubmission(submission);
            feedback.setTaskResponseScore(evaluation.getTaskResponseScore());
            feedback.setCoherenceScore(evaluation.getCoherenceScore());
            feedback.setLexicalScore(evaluation.getLexicalScore());
            feedback.setGrammarScore(evaluation.getGrammarScore());
            feedback.setOverallBand(evaluation.getOverallBand());
            feedback.setErrorsJson(errorsJson);


        } catch (Exception e) {
            log.error("Lỗi xảy ra trong quá trình chấm bài bất đồng bộ cho submission ID {}: {}", submissionId, e.getMessage(), e);
            if (!Thread.currentThread().isInterrupted()) queue.fail(claim);
            return;
        }
        // A database failure here leaves the durable job eligible for recovery after lease expiry.
        queue.complete(claim,feedback);
    }

    private Double calculateOverallBand(
            Long submissionId,
            Double taskScore,
            Double coherenceScore,
            Double lexicalScore,
            Double grammarScore
    ) {
        if (taskScore == null || coherenceScore == null || lexicalScore == null || grammarScore == null) {
            log.error("Kết quả chấm bài từ AI thiếu tiêu chí cho (submissionId: {}): TR={}, CC={}, LR={}, GRA={}", submissionId, taskScore, coherenceScore, lexicalScore, grammarScore);
            // Ném exception để kích hoat retry hoặc đánh dấu FAILED cho submission
            throw new IllegalStateException("Kết quả chấm bài không hợp lệ: thiếu điểm thành phần từ AI");
        }
        double average = (taskScore + coherenceScore + lexicalScore + grammarScore) / 4.0;

        return Math.round(average * 2.0) / 2.0;
    }

    private int countWords(String text) {
        if (text == null || text.isBlank()) {
            return 0;
        }
        return text.trim().split("\\s+").length;
    }
}
