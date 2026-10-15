package com.youpass.backend.service.reading;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.youpass.backend.dto.reading.upload.ReadingUploadPreviewDto;
import com.youpass.backend.entity.ReadingUploadTask;
import com.youpass.backend.enums.TaskStatus;
import com.youpass.backend.repository.reading.ReadingUploadTaskRepository;
import com.youpass.backend.service.extraction.DocumentExtractionManager;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.scheduling.annotation.Async;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

import java.io.ByteArrayInputStream;

@Service
@RequiredArgsConstructor
@Slf4j
public class ReadingAsyncUploadService {

    private final ReadingUploadTaskRepository taskRepository;
    private final DocumentExtractionManager extractionManager;
    private final ReadingAiParserService aiParserService;
    private final ReadingValidationService validationService;
    private final ObjectMapper objectMapper;

    @Async("aiDocProcessingExecutor")
    public void processUploadTaskAsync(
            String taskId,
            byte[] fileBytes,
            String filename,
            String contentType,
            String testTitle,
            Long targetTestGroupId
    ) {
        log.info("Bắt đầu xử lý bất đồng bộ cho Task ID: {}", taskId);
        updateProgress(taskId, 5, "Đang khởi tạo tiến trình xử lý tài liệu...");

        try {
            // 1. Trích xuất text từ file Word (.docx)
            updateProgress(taskId, 15, "Đang trích xuất văn bản từ file " + filename + "...");
            String extractedText = extractionManager.extractText(
                    new ByteArrayInputStream(fileBytes),
                    filename,
                    contentType
            );

            if (extractedText == null || extractedText.isBlank()) {
                throw new IllegalStateException("Không trích xuất được nội dung văn bản từ file: " + filename);
            }

            // 2. Gọi AI phân tích và phân loại 9 dạng câu hỏi
            ReadingUploadPreviewDto rawPreview = aiParserService.parseDocument(
                    extractedText,
                    testTitle,
                    targetTestGroupId,
                    (progress, step) -> updateProgress(taskId, progress, step)
            );

            // 3. Kiểm tra tính hợp lệ và gắn cảnh báo needsAdminReview
            updateProgress(taskId, 90, "Đang kiểm tra và chuẩn hóa dữ liệu câu hỏi...");
            ReadingUploadPreviewDto finalPreview = validationService.validateAndEnrich(rawPreview);

            // 4. Lưu preview JSON vào Task DB và đánh dấu COMPLETED
            String previewJson = objectMapper.writeValueAsString(finalPreview);
            completeTask(taskId, previewJson);
            log.info("Xử lý bất đồng bộ hoàn tất thành công cho Task ID: {}", taskId);

        } catch (Exception e) {
            log.error("Lỗi xảy ra trong tiến trình bất đồng bộ Task ID {}: {}", taskId, e.getMessage(), e);
            failTask(taskId, e.getMessage());
        }
    }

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
