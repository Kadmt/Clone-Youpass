package com.youpass.backend.service.reading;

import com.youpass.backend.enums.TaskStatus;
import com.youpass.backend.repository.reading.ReadingUploadTaskRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.data.jpa.repository.support.SimpleJpaRepository;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

@Service
@RequiredArgsConstructor
public class ReadingUploadTaskProgressService {

    private final ReadingUploadTaskRepository taskRepository;

    @Transactional(propagation = Propagation.REQUIRES_NEW)
    public void updateProgress(String taskId, int progress, String step) {
        taskRepository.findById(taskId).ifPresent(task -> {
            task.setStatus(TaskStatus.PROCESSING);
            task.setProgress(progress);
            task.setCurrentStep(step);
            taskRepository.save(task);
        });
    }

    @Transactional(propagation = Propagation.REQUIRES_NEW)
    public void completeTask(String taskId, String previewJson) {
        taskRepository.findById(taskId).ifPresent(task -> {
            task.setStatus(TaskStatus.COMPLETED);
            task.setProgress(100);
            task.setCurrentStep("Hoàn tất phân tích!");
            task.setPreviewDataJson(previewJson);
            taskRepository.save(task);
        });
    }

    @Transactional(propagation = Propagation.REQUIRES_NEW)
    public void failTask(String taskId, String errorMessage) {
        taskRepository.findById(taskId).ifPresent(task -> {
            task.setStatus(TaskStatus.FAILED);
            task.setCurrentStep("Phân tích tài liệu thất bại");
            task.setErrorMessage(errorMessage);
            taskRepository.save(task);
        });
    }

}
