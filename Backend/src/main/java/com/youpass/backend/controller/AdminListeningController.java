package com.youpass.backend.controller;

import com.youpass.backend.common.constants.UploadMessages;
import com.youpass.backend.dto.listening.upload.ListeningUploadTaskStatusDto;
import com.youpass.backend.entity.ListeningUploadTask;
import com.youpass.backend.service.listening.ListeningAsyncUploadService;
import com.youpass.backend.service.listening.ListeningUploadService;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.multipart.MultipartFile;

import java.io.IOException;
import java.util.Map;

@RestController
@RequestMapping("/api/admin/listening")
@PreAuthorize("hasRole('ADMIN')")
@Slf4j
@RequiredArgsConstructor
public class AdminListeningController {

    private final ListeningUploadService uploadService;
    private final ListeningAsyncUploadService asyncUploadService;
    private final com.youpass.backend.service.listening.ListeningUploadTaskProgressService taskProgressService;

    @GetMapping("/tasks/{taskId}/status")
    public ResponseEntity<ListeningUploadTaskStatusDto> getTaskStatus(@PathVariable("taskId") String taskId) {
        return ResponseEntity.ok(uploadService.getTaskStatus(taskId));
    }

    @PostMapping(value = "/upload-async", consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    public ResponseEntity<Map<String, Object>> uploadAndParseAsync(
            @RequestParam("file") MultipartFile file,
            @RequestParam(value = "testTitle", required = false) String testTitle,
            @RequestParam(value = "targetTestGroupId", required = false) Long targetTestGroupId,
            @RequestParam(required=false) Integer mockTimeLimitSeconds
    ) throws IOException { // Khai báo throws IOException do file.getBytes()

        log.info("Admin upload file đề thi: '{}', size: {} bytes, testTitle: '{}', targetTestGroupId: {}",
                file.getOriginalFilename(), file.getSize(), testTitle, targetTestGroupId);

        if (mockTimeLimitSeconds != null && mockTimeLimitSeconds <= 0)
            throw new IllegalArgumentException("Thời lượng thi thử phải dương.");
        if (file.isEmpty()) {
            return ResponseEntity.badRequest().body(Map.of("error", UploadMessages.FILE_EMPTY));
        }

        String originalName = file.getOriginalFilename();
        if (originalName == null || !originalName.toLowerCase(java.util.Locale.ROOT).endsWith(".docx")) {
            return ResponseEntity.badRequest().body(Map.of("error", UploadMessages.FILE_INVALID_FORMAT));
        }

        // 1. Tạo Task (Nếu quá 2 task, tự động ném TaskRejectException -> GlobalExceptionHandler bắt và trả về HTTP 429)


        // 2. Lấy dữ liệu an toàn trước khi vào Async
        byte[] fileBytes = file.getBytes();
        ListeningUploadTask task = uploadService.initUploadTask(originalName, targetTestGroupId);
        String contentType = file.getContentType();
        String fileName = file.getOriginalFilename();

        // 3. Kích hoạt ThreadPool chạy phân tích ngầm (truyền fileBytes, KHÔNG truyền inputStream của request)
        try {
            asyncUploadService.processUploadTaskAsync(
                task.getId(),
                fileName,
                contentType,
                fileBytes,
                testTitle,
                targetTestGroupId, mockTimeLimitSeconds
        );
        } catch (org.springframework.core.task.TaskRejectedException ex) {
            taskProgressService.failTask(task.getId(), "Không thể khởi chạy xử lý tài liệu.");
            throw ex;
        }

        // 4. Trả về ngay HTTP 202 Accepted
        return ResponseEntity.status(HttpStatus.ACCEPTED).body(Map.of(
                "taskId", task.getId(),
                "status", "PROCESSING",
                "message", UploadMessages.TASK_ACCEPTED
        ));

    }
}
