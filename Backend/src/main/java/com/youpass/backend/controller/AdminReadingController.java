package com.youpass.backend.controller;

import com.youpass.backend.common.constants.UploadMessages;
import com.youpass.backend.dto.reading.upload.ReadingUploadTaskStatusDto;
import com.youpass.backend.dto.reading.upload.SaveReadingTestRequest;
import com.youpass.backend.service.upload.ExamUploadQueue;
import com.youpass.backend.service.upload.ExamUploadQueue.Skill;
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
import java.util.Map;
import java.util.UUID;

@RestController
@RequestMapping("/api/admin/reading")
@RequiredArgsConstructor
@Slf4j
@PreAuthorize("hasRole('ADMIN')")
public class AdminReadingController {

    private final ReadingUploadService uploadService;
    private final ExamUploadQueue queue;

    /**
     * Endpoint 1: Upload file đề thi Word (.docx) xử lí edge case (file khác) và xử lý bất đồng bộ
     * Trả về HTTP 202 Accepted kèm taskId để Frontend Polling tiến trình
     */
    @PostMapping(value = "/upload-async", consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    public ResponseEntity<Map<String, Object>> uploadAndParseAsync(
            @RequestHeader(value = "Idempotency-Key", required = false) UUID requestKey,
            @RequestParam("file") MultipartFile file,
            @RequestParam(value = "testTitle", required = false) String testTitle,
            @RequestParam(value = "targetTestGroupId", required = false) Long targetTestGroupId
    ) throws IOException { // Khai báo throws IOException do file.getBytes()

        log.info("Admin upload file đề thi: '{}', size: {} bytes, testTitle: '{}', targetTestGroupId: {}",
                file.getOriginalFilename(), file.getSize(), testTitle, targetTestGroupId);

        if (file.isEmpty()) {
            return ResponseEntity.badRequest().body(Map.of("error", UploadMessages.FILE_EMPTY));
        }

        String originalName = file.getOriginalFilename();
        if (originalName == null || !originalName.toLowerCase(java.util.Locale.ROOT).endsWith(".docx")) {
            return ResponseEntity.badRequest().body(Map.of("error", UploadMessages.FILE_INVALID_FORMAT));
        }

        var task = queue.accept(Skill.READING, requestKey, originalName, file.getContentType(),
                file.getBytes(), testTitle, targetTestGroupId, null);
        return ResponseEntity.status(HttpStatus.ACCEPTED).body(Map.of(
                "taskId", task.id(),
                "status", task.status(),
                "message", UploadMessages.TASK_ACCEPTED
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
