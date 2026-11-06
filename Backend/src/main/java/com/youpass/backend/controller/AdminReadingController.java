package com.youpass.backend.controller;

import com.youpass.backend.common.constants.ReadingUploadMessages;
import com.youpass.backend.dto.reading.upload.ReadingUploadTaskStatusDto;
import com.youpass.backend.dto.reading.upload.SaveReadingTestRequest;
import com.youpass.backend.entity.ReadingUploadTask;
import com.youpass.backend.service.reading.ReadingAsyncUploadService;
import com.youpass.backend.service.reading.ReadingUploadService;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.multipart.MultipartFile;

import java.io.IOException;
import java.io.InputStream;
import java.util.Map;

@RestController
@RequestMapping("/api/admin/reading")
@RequiredArgsConstructor
@Slf4j
@PreAuthorize("hasRole('ADMIN')")
public class AdminReadingController {

    private final ReadingUploadService uploadService;
    private final ReadingAsyncUploadService asyncUploadService;

    /**
     * Endpoint 1: Upload file đề thi Word (.docx) xử lí edge case (file khác) và xử lý bất đồng bộ
     * Trả về HTTP 202 Accepted kèm taskId để Frontend Polling tiến trình
     */
    @PostMapping(value = "/upload-async", consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    public ResponseEntity<Map<String, Object>> uploadAndParseAsync(
            @RequestParam("file") MultipartFile file,
            @RequestParam(value = "testTitle", required = false) String testTitle,
            @RequestParam(value = "targetTestGroupId", required = false) Long targetTestGroupId
    ) throws IOException { // Khai báo throws IOException do file.getBytes()

        log.info("Admin upload file đề thi: '{}', size: {} bytes, testTitle: '{}', targetTestGroupId: {}",
                file.getOriginalFilename(), file.getSize(), testTitle, targetTestGroupId);

        if (file.isEmpty()) {
            return ResponseEntity.badRequest().body(Map.of("error", ReadingUploadMessages.FILE_EMPTY));
        }

        String originalName = file.getOriginalFilename();
        if (originalName == null || !originalName.toLowerCase().endsWith(".docx")) {
            return ResponseEntity.badRequest().body(Map.of("error", ReadingUploadMessages.FILE_INVALID_FORMAT));
        }

        // 1. Tạo Task (Nếu quá 2 task, tự động ném TaskRejectException -> GlobalExceptionHandler bắt và trả về HTTP 429)
        ReadingUploadTask task = uploadService.initUploadTask(originalName, targetTestGroupId);

        // 2. Lấy dữ liệu an toàn trước khi vào Async
        byte[] fileBytes = file.getBytes();
        String contentType = file.getContentType();
        String fileName = file.getOriginalFilename();

        // 3. Kích hoạt ThreadPool chạy phân tích ngầm (truyền fileBytes, KHÔNG truyền inputStream của request)
        asyncUploadService.processUploadTaskAsync(
                task.getId(),
                fileName,
                contentType,
                fileBytes,
                testTitle,
                targetTestGroupId
                );

        // 4. Trả về ngay HTTP 202 Accepted
        return ResponseEntity.status(HttpStatus.ACCEPTED).body(Map.of(
                "taskId", task.getId(),
                "status", "PROCESSING",
                "message", ReadingUploadMessages.TASK_ACCEPTED
        ));
    }
    /**
     * Endpoint 2: Polling trạng thái tiến trình (progress %, step, previewData)
     */
    @GetMapping("/tasks/{taskId}/status")
    public ResponseEntity<ReadingUploadTaskStatusDto> getTaskStatus(@PathVariable("taskId") String taskId) {
        ReadingUploadTaskStatusDto statusDto = uploadService.getTaskStatus(taskId);
        return ResponseEntity.ok(statusDto);
    }

    /**
     * Endpoint 3: Xác nhận lưu toàn bộ đề thi đã được Admin duyệt vào Database
     */
    @PostMapping("/confirm-save")
    public ResponseEntity<Map<String, Object>> confirmSave(@Valid @RequestBody SaveReadingTestRequest request) {
        log.info("Admin xác nhận lưu đề thi: '{}', passages count: {}", 
                request.getTestTitle(), 
                request.getPassages() != null ? request.getPassages().size() : 0);

        Map<String, Object> result = uploadService.confirmAndSaveReadingTest(request);
        return ResponseEntity.ok(result);
    }
}
