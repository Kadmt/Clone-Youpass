package com.youpass.backend.service.listening;


import com.youpass.backend.common.constants.ReadingUploadMessages;
import com.youpass.backend.dto.reading.upload.ReadingUploadPreviewDto;
import com.youpass.backend.dto.reading.upload.ReadingUploadTaskStatusDto;
import com.youpass.backend.entity.ListeningUploadTask;
import com.youpass.backend.entity.ReadingUploadTask;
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

    public ListeningUploadTask initUploadTask(String filename, Long targetTestGroupId) {

        String currentAdmin = SecurityContextHolder.getContext().getAuthentication().getName();
        long activeTaskCount = taskRepository.countByCreatedByAndStatusIn(
                currentAdmin,
                List.of(TaskStatus.PENDING, TaskStatus.PROCESSING)
        );
        if (activeTaskCount >= 2) {
            throw new TaskRejectException(String.format(ReadingUploadMessages.RATE_LIMIT_EXCEEDED, activeTaskCount));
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

}
