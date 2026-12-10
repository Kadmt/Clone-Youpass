package com.youpass.backend.service.listening;

import com.youpass.backend.dto.listening.upload.ListeningUploadPreviewDto;
import com.youpass.backend.service.extraction.DocumentExtractionManager;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.scheduling.annotation.Async;
import org.springframework.stereotype.Service;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.io.ByteArrayInputStream;

@Service
@Slf4j
@RequiredArgsConstructor
public class ListeningAsyncUploadService {

    private final ListeningUploadTaskProgressService taskProgressService;
    private final DocumentExtractionManager extractionManager;
    private final ListeningAiParserService aiParserService;
    private final ObjectMapper objectMapper;
    private final ListeningValidationService validationService;

    @Async("aiDocProcessingExecutor")
    public void processUploadTaskAsync(String taskId,
                                       String filename,
                                       String contentType,
                                       byte[] fileBytes,
                                       String testTitle,
                                       Long targetTestGroupId, Integer mockTimeLimitSeconds) {
        log.info("Bắt đầu xử lý bất đồng bộ cho Task ID: {}", taskId);


        try {
            taskProgressService.updateProgress(taskId, 5, "Đang khởi tạo tiến trình xử lý tài liệu...");

            // 1. Trích xuất text từ file Word (.docx)
            taskProgressService.updateProgress(taskId, 15, "Đang trích xuất văn bản từ file " + filename + "...");
            String extractedText = extractionManager.extractText(new ByteArrayInputStream(fileBytes), filename, contentType );

            if (extractedText == null || extractedText.isBlank()) {
                throw new IllegalStateException("Không trích xuất được nội dung văn bản từ file: " + filename);
            }

            // 2. Gọi AI phân tích và phân loại nhiều dạng câu hỏi
            ListeningUploadPreviewDto rawPreview = aiParserService.parseDocument(extractedText);
            if (rawPreview == null) {
                rawPreview = new ListeningUploadPreviewDto();
            }

            rawPreview.setMockTimeLimitSeconds(mockTimeLimitSeconds);
            if (testTitle != null && !testTitle.isBlank()) {
                rawPreview.setTestTitle(testTitle);
            }

            if (targetTestGroupId != null) {
                rawPreview.setTargetTestGroupId(targetTestGroupId);
            }

            // 3. Kiểm tra tính hợp lệ và tạo issues tại gốc preview
            taskProgressService.updateProgress(taskId, 90, "Đang kiểm tra và chuẩn hóa dữ liệu câu hỏi...");
            ListeningUploadPreviewDto finalPreview = validationService.validateAndEnrich(rawPreview);

            // 4. Lưu preview JSON vào Task DB và đánh dấu COMPLETED
            String previewJson = objectMapper.writeValueAsString(finalPreview);
            taskProgressService.completeTask(taskId, previewJson);
            log.info("Xử lý bất đồng bộ hoàn tất thành công cho Task ID: {}", taskId);

        } catch (Exception e) {
            log.error("Lỗi xảy ra trong tiến trình bất đồng bộ Task ID {}: {}", taskId, e.getMessage(), e);
            taskProgressService.failTask(taskId, e.getMessage());
        }
    }
}
