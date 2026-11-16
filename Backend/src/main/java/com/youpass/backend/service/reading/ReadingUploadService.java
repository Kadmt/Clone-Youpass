package com.youpass.backend.service.reading;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.youpass.backend.common.constants.UploadMessages;
import com.youpass.backend.dto.reading.upload.*;
import com.youpass.backend.entity.*;
import com.youpass.backend.enums.TaskStatus;
import com.youpass.backend.exception.business.ResourceNotFoundException;
import com.youpass.backend.exception.system.TaskRejectException;
import com.youpass.backend.repository.TestGroupRepository;
import com.youpass.backend.repository.reading.*;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

@Service
@RequiredArgsConstructor
@Slf4j
public class ReadingUploadService {

    private final ReadingUploadTaskRepository taskRepository;
    private final TestGroupRepository testGroupRepository;
    private final ReadingPassageRepository passageRepository;
    private final ReadingQuestionGroupRepository questionGroupRepository;
    private final ReadingQuestionRepository questionRepository;
    private final ReadingAnswerRepository answerRepository;
    private final ObjectMapper objectMapper;
    private final ReadingValidationService validationService;

    /**
     * Tạo một task mới và lưu vào DB ở trạng thái PENDING
     */
    @Transactional
    @PreAuthorize("hasRole('ADMIN')")
    public ReadingUploadTask initUploadTask(String filename, Long targetTestGroupId) {
        validateTarget(targetTestGroupId);

        String currentAdmin = SecurityContextHolder.getContext().getAuthentication().getName();
        long activeTaskCount = taskRepository.countByCreatedByAndStatusIn(
                currentAdmin,
                List.of(TaskStatus.PENDING, TaskStatus.PROCESSING)
        );
        if (activeTaskCount >= 2) {
            throw new TaskRejectException(String.format(UploadMessages.RATE_LIMIT_EXCEEDED, activeTaskCount));
        }

        String taskId = UUID.randomUUID().toString();
        ReadingUploadTask task = new ReadingUploadTask();
        task.setId(taskId);
        task.setStatus(TaskStatus.PENDING);
        task.setProgress(0);
        task.setCurrentStep("Tiếp nhận file " + filename);
        task.setTargetTestGroupId(targetTestGroupId);
        task.setCreatedBy(currentAdmin);
        return taskRepository.save(task);
    }

    /**
     * Lấy trạng thái của Task phục vụ Polling từ Frontend
     */
    @Transactional(readOnly = true)
    public ReadingUploadTaskStatusDto getTaskStatus(String taskId) {
        ReadingUploadTask task = taskRepository.findById(taskId)
                .orElseThrow(() -> new ResourceNotFoundException("Không tìm thấy task upload với ID: " + taskId));

        ReadingUploadPreviewDto previewData = null;
        if (task.getPreviewDataJson() != null && !task.getPreviewDataJson().isBlank()) {
            try {
                previewData = objectMapper.readValue(task.getPreviewDataJson(), ReadingUploadPreviewDto.class);
            } catch (Exception e) {
                log.error("Không thể deserialize preview data từ task {}: {}", taskId, e.getMessage());
            }
        }

        return ReadingUploadTaskStatusDto.builder()
                .taskId(task.getId())
                .status(task.getStatus())
                .progress(task.getProgress())
                .currentStep(task.getCurrentStep())
                .errorMessage(task.getErrorMessage())
                .previewData(previewData)
                .build();
    }

    /**
     * Xác nhận lưu toàn bộ đề thi đã được Admin duyệt vào 5 bảng Database
     */
    @Transactional
    public Map<String, Object> confirmAndSaveReadingTest(SaveReadingTestRequest request) {
        ReadingUploadPreviewDto preview = validationService.validateAndEnrich(
                ReadingUploadPreviewDto.builder().passages(request == null ? null : request.getPassages()).build());
        if (com.youpass.backend.service.validation.UploadValidationSupport.hasErrors(preview.getIssues()))
            throw new com.youpass.backend.exception.business.UploadValidationException(preview.getIssues());
        validateTarget(request.getTargetTestGroupId());

        TestGroup testGroup;
        boolean isNewTestGroup = false;

        // 1. Xác định hoặc tạo mới TestGroup
        if (request.getTargetTestGroupId() != null) {
            testGroup = testGroupRepository.findById(request.getTargetTestGroupId())
                    .orElseThrow(() -> new ResourceNotFoundException("Không tìm thấy TestGroup với ID: " + request.getTargetTestGroupId()));
            log.info("Lưu bổ sung các bài đọc vào TestGroup có sẵn ID: {}", testGroup.getId());
        } else {
            testGroup = new TestGroup();
            testGroup.setSkillType("reading");
            testGroup.setTitle(request.getTestTitle() != null && !request.getTestTitle().isBlank() 
                    ? request.getTestTitle() 
                    : "IELTS Reading Test");
            testGroup = testGroupRepository.save(testGroup);
            isNewTestGroup = true;
            log.info("Đã tạo mới TestGroup ID: {}", testGroup.getId());
        }

        int totalPassages = 0;
        int totalQuestions = 0;

        // 2. Lưu từng ReadingPassage
        for (PassagePreviewDto passageDto : request.getPassages()) {
            totalPassages++;

            ReadingPassage passage = new ReadingPassage();
            passage.setTestGroup(testGroup);
            passage.setOrderIndex(passageDto.getOrderIndex() != null ? passageDto.getOrderIndex() : totalPassages);
            passage.setTitle(passageDto.getTitle() != null ? passageDto.getTitle() : "Reading Passage " + totalPassages);
            passage.setContent(passageDto.getContent());
            passage = passageRepository.save(passage);

            if (passageDto.getQuestionGroups() == null) {
                continue;
            }

            int groupIndex = 0;
            // 3. Lưu từng ReadingQuestionGroup
            for (QuestionGroupPreviewDto groupDto : passageDto.getQuestionGroups()) {
                groupIndex++;

                ReadingQuestionGroup group = new ReadingQuestionGroup();
                group.setPassage(passage);
                group.setOrderIndex(groupDto.getOrderIndex() != null ? groupDto.getOrderIndex() : groupIndex);
                group.setGroupType(groupDto.getGroupType());
                group.setImageUrl(groupDto.getImageUrl());
                group.setInstruction(groupDto.getInstruction());
                group.setSharedContent(groupDto.getSharedContent());
                group = questionGroupRepository.save(group);

                if (groupDto.getQuestions() == null) {
                    continue;
                }

                // 4. Lưu từng ReadingQuestion và ReadingAnswer
                for (QuestionPreviewDto qDto : groupDto.getQuestions()) {
                    totalQuestions++;

                    ReadingQuestion question = new ReadingQuestion();
                    question.setPassage(passage); // Tương thích ngược với ReadingService
                    question.setQuestionGroup(group);
                    question.setOrderIndex(qDto.getQuestionNumber() != null ? qDto.getQuestionNumber() : totalQuestions);
                    question.setQuestionText(qDto.getQuestionText());
                    question.setQuestionType(qDto.getQuestionType());

                    String ansKey = (qDto.getAnswer() != null && qDto.getAnswer().getAnswerKey() != null)
                            ? qDto.getAnswer().getAnswerKey().trim()
                            : "";
                    question.setCorrectAnswer(ansKey);
                    question.setOptionsJson(qDto.getOptionsJson());
                    question = questionRepository.save(question);

                    // 5. Bóc tách đáp án & lời giải vào ReadingAnswer
                    if (qDto.getAnswer() != null) {
                        AnswerPreviewDto ansDto = qDto.getAnswer();
                        ReadingAnswer answer = new ReadingAnswer();
                        answer.setQuestion(question);
                        answer.setAnswerKey(ansDto.getAnswerKey());
                        answer.setNormalizedAnswer(ansDto.getNormalizedAnswer() != null 
                                ? ansDto.getNormalizedAnswer() 
                                : ansKey.toLowerCase());
                        answer.setIsPrimary(true);
                        answer.setExplanation(ansDto.getExplanation());
                        answer.setQuoteInPassage(ansDto.getQuoteInPassage());
                        answer.setParagraphReference(ansDto.getParagraphReference());
                        answerRepository.save(answer);
                    }
                }
            }
        }

        Map<String, Object> result = new HashMap<>();
        result.put("success", true);
        result.put("message", isNewTestGroup ? "Tạo đề thi mới thành công!" : "Lưu bổ sung bài đọc vào đề thi thành công!");
        result.put("testGroupId", testGroup.getId());
        result.put("testTitle", testGroup.getTitle());
        result.put("passagesSaved", totalPassages);
        result.put("questionsSaved", totalQuestions);

        log.info("Lưu đề thi hoàn tất cho TestGroup ID: {} ({} Passages, {} Questions)", 
                testGroup.getId(), totalPassages, totalQuestions);
        return result;
    }

    private void validateTarget(Long id) {
        if (id == null) return;
        TestGroup target = testGroupRepository.findById(id)
                .orElseThrow(() -> new ResourceNotFoundException("Không tìm thấy TestGroup: " + id));
        if (!"reading".equalsIgnoreCase(target.getSkillType()))
            throw new IllegalArgumentException("TestGroup không thuộc kỹ năng reading.");
    }
}
