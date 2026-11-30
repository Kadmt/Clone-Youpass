package com.youpass.backend.service.writing;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.youpass.backend.dto.request.SubmitWritingRequest;
import com.youpass.backend.dto.response.writing.SubmissionWritingListDto;
import com.youpass.backend.dto.response.writing.WritingDetailDto;
import com.youpass.backend.dto.response.writing.WritingFeedbackDetailDto;
import com.youpass.backend.dto.response.writing.WritingFeedbackJsonPayload;
import com.youpass.backend.dto.response.writing.WritingListDto;
import com.youpass.backend.dto.response.writing.WritingSubmissionStatusDto;
import com.youpass.backend.entity.Submission;
import com.youpass.backend.entity.User;
import com.youpass.backend.entity.WritingFeedback;
import com.youpass.backend.entity.WritingPrompt;
import com.youpass.backend.enums.SubmissionStatus;
import com.youpass.backend.enums.WritingTaskNumber;
import com.youpass.backend.exception.business.ResourceNotFoundException;
import com.youpass.backend.repository.SubmissionRepository;
import com.youpass.backend.repository.UserRepository;
import com.youpass.backend.repository.writing.WritingFeedBackRepository;
import com.youpass.backend.repository.writing.WritingPromptRepository;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;

import java.util.*;

@Service
@RequiredArgsConstructor
@Slf4j
public class WritingService {

    private final WritingPromptRepository writingPromptRepository;
    private final WritingFeedBackRepository writingFeedBackRepository;
    private final SubmissionRepository submissionRepository;
    private final UserRepository userRepository;
    private final WritingAsyncGradingService writingAsyncGradingService;
    private final ObjectMapper objectMapper;

    // lấy toàn bộ các bài writing
    public List<WritingListDto> getAllWritingPrompt() {
        List<WritingPrompt> writingPrompts = writingPromptRepository.findAvailable();

        return writingPrompts.stream().map(prompt -> WritingListDto.builder()
                .id(prompt.getId())
                .title(prompt.getTitle())
                .type(prompt.getType())
                .taskNumber(prompt.getTaskNumber())
                .imageUrl(prompt.getTaskNumber() == WritingTaskNumber.TASK1 ? prompt.getImageUrl() : null)
                .build()).toList();
    }

    // làm 1 bài writing (lấy chi tiết đề bài)
    public WritingDetailDto getOneWritingPrompt(Long id) {
        WritingPrompt writingPrompt = writingPromptRepository.findAvailableById(id)
                .orElseThrow(() -> new ResourceNotFoundException("Can not find prompt with Id: " + id));

        return WritingDetailDto.builder()
                .id(writingPrompt.getId())
                .title(writingPrompt.getTitle())
                .content(writingPrompt.getContent())
                .imageUrl(writingPrompt.getImageUrl())
                .build();
    }

    // Nộp bài viết và kích hoạt chấm bất đồng bộ
    @Transactional
    public WritingSubmissionStatusDto submitWritingEssay(Long userId, Long promptId, SubmitWritingRequest request) {
        WritingPrompt prompt = writingPromptRepository.lockAvailableById(promptId)
                .orElseThrow(() -> new ResourceNotFoundException("Can not find prompt with Id: " + promptId));

        User user = userRepository.findById(userId)
                .orElseThrow(() -> new ResourceNotFoundException("Can not find user with Id: " + userId));

        Submission submission = new Submission();
        submission.setUser(user);
        submission.setSkillType("writing");
        submission.setReferenceId(prompt.getId());
        submission.setAnswerData(request.getAnswer());
        submission.setDuration(request.getDuration());
        submission.setStatus(SubmissionStatus.PROCESSING);
        submission.setScore(0);

        Submission savedSubmission = submissionRepository.save(submission);

        TransactionSynchronizationManager.registerSynchronization(new TransactionSynchronization() {
            @Override
            public void afterCommit() {
                writingAsyncGradingService.gradeSubmissionAsync(savedSubmission.getId());
            }
        });

        return WritingSubmissionStatusDto.builder()
                .submissionId(savedSubmission.getId())
                .status(savedSubmission.getStatus())
                .message("Bài viết đã được gửi thành công và đang được AI chấm điểm.")
                .createdAt(savedSubmission.getCreatedAt())
                .build();
    }

    public record RetirementRequest(String correctionReason) {}
    public record Retirement(long resourceId, String status) {}

    @Transactional
    public Retirement retire(long id, RetirementRequest request, String admin) {
        if (request == null || request.correctionReason() == null || request.correctionReason().isBlank())
            throw new IllegalArgumentException("Cần lý do ngừng sử dụng đề.");
        int changed = writingPromptRepository.retire(id,admin,request.correctionReason().trim());
        if (changed == 0 && !writingPromptRepository.existsById(id))
            throw new ResourceNotFoundException("Không tìm thấy đề Writing: " + id);
        return new Retirement(id,"RETIRED");
    }

    // Xem chi tiết bài nộp và kết quả chấm điểm (dùng cho polling & view review)
    public WritingFeedbackDetailDto getWritingSubmissionDetail(Long userId, Long submissionId) {
        Submission submission = submissionRepository.findById(submissionId)
                .orElseThrow(() -> new ResourceNotFoundException("Can not find submission with Id: " + submissionId));

        if (!submission.getUser().getId().equals(userId)) {
            throw new ResourceNotFoundException("Can not find submission with Id: " + submissionId);
        }

        WritingPrompt prompt = writingPromptRepository.findById(submission.getReferenceId()).orElse(null);

        WritingFeedbackDetailDto.WritingFeedbackDetailDtoBuilder builder = WritingFeedbackDetailDto.builder()
                .submissionId(submission.getId())
                .status(submission.getStatus())
                .promptTitle(prompt != null ? prompt.getTitle() : null)
                .promptContent(prompt != null ? prompt.getContent() : null)
                .taskNumber(prompt != null ? prompt.getTaskNumber() : null)
                .taskType(prompt != null ? prompt.getType() : null)
                .imageUrl(prompt != null ? prompt.getImageUrl() : null)
                .essay(submission.getAnswerData())
                .duration(submission.getDuration())
                .createdAt(submission.getCreatedAt());

        if (submission.getStatus() == SubmissionStatus.COMPLETED) {
            WritingFeedback feedback = writingFeedBackRepository.findBySubmissionId(submissionId).orElse(null);
            if (feedback != null) {
                builder.taskResponseScore(feedback.getTaskResponseScore())
                        .coherenceScore(feedback.getCoherenceScore())
                        .lexicalScore(feedback.getLexicalScore())
                        .grammarScore(feedback.getGrammarScore())
                        .overallBand(feedback.getOverallBand());

                if (feedback.getErrorsJson() != null && !feedback.getErrorsJson().isBlank()) {
                    try {
                        WritingFeedbackJsonPayload payload = objectMapper.readValue(feedback.getErrorsJson(), WritingFeedbackJsonPayload.class);
                        builder.taskResponseFeedback(payload.getTaskResponseFeedback())
                                .coherenceFeedback(payload.getCoherenceFeedback())
                                .lexicalFeedback(payload.getLexicalFeedback())
                                .grammarFeedback(payload.getGrammarFeedback())
                                .inlineErrors(payload.getInlineErrors())
                                .improvedSample(payload.getImprovedSample())
                                .wordCount(payload.getWordCount());
                    } catch (Exception e) {
                        log.error("Lỗi parse errorsJson cho submission ID {}: {}", submissionId, e.getMessage());
                    }
                }
            }
        }

        return builder.build();
    }

    // lấy lịch sử của tất cả các bài writing
    public List<SubmissionWritingListDto> getAllWritingSubmission(Long userId) {
        List<Submission> allWritingSubmission = submissionRepository.findByUserIdAndSkillType(userId, "writing");
        if (allWritingSubmission.isEmpty()) {
            return Collections.emptyList();
        }

        List<Long> referenceIds = allWritingSubmission.stream()
                .map(Submission::getReferenceId)
                .distinct()  // tránh lặp
                .toList();

        List<Long> submissionIds = allWritingSubmission.stream()
                .map(Submission::getId)
                .toList();

        List<WritingPrompt> writingList = writingPromptRepository.findAllById(referenceIds);

        Map<Long, WritingPrompt> promptWithId = new HashMap<>();
        for (WritingPrompt wp : writingList) {
            promptWithId.put(wp.getId(), wp);
        }

        List<WritingFeedback> feedbackList = writingFeedBackRepository.findAllBySubmissionIdIn(submissionIds);
        Map<Long, WritingFeedback> feedbackWithSubId = new HashMap<>();
        for (WritingFeedback fb : feedbackList) {
            feedbackWithSubId.put(fb.getSubmission().getId(), fb);
        }

        return allWritingSubmission.stream().map(s -> {
            WritingPrompt wp = promptWithId.get(s.getReferenceId());
            WritingFeedback fb = feedbackWithSubId.get(s.getId());
            return SubmissionWritingListDto.builder()
                    .id(s.getId())
                    .taskNumber(wp != null ? wp.getTaskNumber() : null)
                    .taskType(wp != null ? wp.getType() : null)
                    .score(fb != null ? fb.getOverallBand() : null)
                    .status(s.getStatus())
                    .title(wp != null ? wp.getTitle() : null)
                    .duration(s.getDuration())
                    .createdAt(s.getCreatedAt())
                    .build();
        }).toList();
    }
}
