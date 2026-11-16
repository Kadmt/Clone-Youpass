package com.youpass.backend.service.listening;


import com.youpass.backend.common.constants.UploadMessages;
import com.youpass.backend.dto.listening.upload.ListeningUploadPreviewDto;
import com.youpass.backend.dto.listening.upload.ListeningUploadTaskStatusDto;
import com.youpass.backend.entity.ListeningUploadTask;
import com.youpass.backend.enums.TaskStatus;
import com.youpass.backend.exception.business.ResourceNotFoundException;
import com.youpass.backend.exception.system.TaskRejectException;
import com.youpass.backend.repository.listening.ListeningUploadTaskRepository;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import tools.jackson.databind.ObjectMapper;

import java.util.List;
import java.util.UUID;

@Service
@RequiredArgsConstructor
@Slf4j
public class ListeningUploadService {

    private final ListeningUploadTaskRepository taskRepository;
    private final ObjectMapper objectMapper;
    private final com.youpass.backend.repository.TestGroupRepository testGroupRepository;

    public ListeningUploadTask initUploadTask(String filename, Long targetTestGroupId) {
        if (targetTestGroupId != null) {
            var target = testGroupRepository.findById(targetTestGroupId)
                    .orElseThrow(() -> new ResourceNotFoundException("Không tìm thấy TestGroup: " + targetTestGroupId));
            if (!"listening".equalsIgnoreCase(target.getSkillType()))
                throw new IllegalArgumentException("TestGroup không thuộc kỹ năng listening.");
        }

        String currentAdmin = SecurityContextHolder.getContext().getAuthentication().getName();
        long activeTaskCount = taskRepository.countByCreatedByAndStatusIn(
                currentAdmin,
                List.of(TaskStatus.PENDING, TaskStatus.PROCESSING)
        );
        if (activeTaskCount >= 2) {
            throw new TaskRejectException(String.format(UploadMessages.RATE_LIMIT_EXCEEDED, activeTaskCount));
        }

        String taskId = UUID.randomUUID().toString();
        ListeningUploadTask task = new ListeningUploadTask();
        task.setId(taskId);
        task.setStatus(TaskStatus.PENDING);
        task.setProgress(0);
        task.setCurrentStep("Tiếp nhận file " + filename);
        task.setTargetTestGroupId(targetTestGroupId);
        task.setCreatedBy(currentAdmin);
        return taskRepository.save(task);

    }

    @Transactional(readOnly = true)
    public ListeningUploadTaskStatusDto getTaskStatus(String taskId) {
        ListeningUploadTask task = taskRepository.findById(taskId)
                .orElseThrow(() -> new ResourceNotFoundException("Không tìm thấy task upload với ID: " + taskId));

        ListeningUploadPreviewDto previewData = null;
        if (task.getPreviewDataJson() != null && !task.getPreviewDataJson().isBlank()) {
            try {
                previewData = objectMapper.readValue(task.getPreviewDataJson(), ListeningUploadPreviewDto.class);
            } catch (Exception e) {
                log.error("Không thể deserialize preview data từ task {}: {}", taskId, e.getMessage());
            }
        }
        return ListeningUploadTaskStatusDto.builder()
                .taskId(task.getId())
                .status(task.getStatus())
                .progress(task.getProgress())
                .currentStep(task.getCurrentStep())
                .errorMessage(task.getErrorMessage())
                .previewData(previewData)
                .build();
    }

}
