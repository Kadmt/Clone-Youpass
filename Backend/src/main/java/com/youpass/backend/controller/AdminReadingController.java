package com.youpass.backend.controller;

import com.youpass.backend.dto.reading.upload.ReadingUploadTaskStatusDto;
import com.youpass.backend.dto.reading.upload.SaveReadingTestRequest;
import com.youpass.backend.entity.ReadingUploadTask;
import com.youpass.backend.service.reading.ReadingAsyncUploadService;
import com.youpass.backend.service.reading.ReadingUploadService;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.multipart.MultipartFile;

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
     * Endpoint 1: Upload file đề thi Word (.docx) và xử lý bất đồng bộ
     * Trả về HTTP 202 Accepted kèm taskId để Frontend Polling tiến trình
     */
    @PostMapping(value = "/upload-async", consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    public ResponseEntity<Map<String, Object>> uploadAndParseAsync(
            @RequestParam("file") MultipartFile file,
            @RequestParam(value = "testTitle", required = false) String testTitle,
            @RequestParam(value = "targetTestGroupId", required = false) Long targetTestGroupId
    ) {
        log.info("Admin upload file đề thi: '{}', size: {} bytes, testTitle: '{}', targetTestGroupId: {}", 
                file.getOriginalFilename(), file.getSize(), testTitle, targetTestGroupId);

        if (file == null || file.isEmpty()) {
            return ResponseEntity.badRequest().body(Map.of("error", "File tải lên không được để trống."));
        }

        try {
            // 1. Tạo Task trong Database ở trạng thái PENDING
            ReadingUploadTask task = uploadService.initUploadTask(file.getOriginalFilename(), targetTestGroupId);

            // 2. Kích hoạt ThreadPool chạy phân tích ngầm
            byte[] fileBytes = file.getBytes();
            asyncUploadService.processUploadTaskAsync(
                    task.getId(),
                    fileBytes,
                    file.getOriginalFilename(),
                    file.getContentType(),
                    testTitle,
                    targetTestGroupId
            );

            // 3. Trả về ngay HTTP 202 kèm taskId
            return ResponseEntity.status(HttpStatus.ACCEPTED).body(Map.of(
                    "taskId", task.getId(),
                    "status", "PROCESSING",
                    "message", "File đã được tiếp nhận thành công. Tiến trình phân tích AI đang chạy ngầm."
            ));

        } catch (Exception e) {
            log.error("Lỗi khi tiếp nhận file upload: {}", e.getMessage(), e);
            return ResponseEntity.status(HttpStatus.INTERNAL_SERVER_ERROR)
                    .body(Map.of("error", "Lỗi tiếp nhận file: " + e.getMessage()));
        }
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
    public ResponseEntity<Map<String, Object>> confirmSave(@RequestBody SaveReadingTestRequest request) {
        log.info("Admin xác nhận lưu đề thi: '{}', passages count: {}", 
                request.getTestTitle(), 
                request.getPassages() != null ? request.getPassages().size() : 0);

        Map<String, Object> result = uploadService.confirmAndSaveReadingTest(request);
        return ResponseEntity.ok(result);
    }
}
