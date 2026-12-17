package com.youpass.backend.controller;

import com.youpass.backend.common.constants.UploadMessages;
import com.youpass.backend.dto.listening.upload.ListeningUploadTaskStatusDto;
import com.youpass.backend.service.upload.ExamUploadQueue;
import com.youpass.backend.service.upload.ExamUploadQueue.Skill;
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
import java.util.UUID;
import org.springframework.web.bind.annotation.RequestHeader;

@RestController
@RequestMapping("/api/admin/listening")
@PreAuthorize("hasRole('ADMIN')")
@Slf4j
@RequiredArgsConstructor
public class AdminListeningController {

    private final ListeningUploadService uploadService;
    private final ExamUploadQueue queue;

    @GetMapping("/tasks/{taskId}/status")
    public ResponseEntity<ListeningUploadTaskStatusDto> getTaskStatus(@PathVariable("taskId") String taskId) {
        return ResponseEntity.ok(uploadService.getTaskStatus(taskId));
    }

    @PostMapping(value = "/upload-async", consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    public ResponseEntity<Map<String, Object>> uploadAndParseAsync(
            @RequestHeader(value = "Idempotency-Key", required = false) UUID requestKey,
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

        var task = queue.accept(Skill.LISTENING, requestKey, originalName, file.getContentType(),
                file.getBytes(), testTitle, targetTestGroupId, mockTimeLimitSeconds);
        return ResponseEntity.status(HttpStatus.ACCEPTED).body(Map.of(
                "taskId", task.id(),
                "status", task.status(),
                "message", UploadMessages.TASK_ACCEPTED
        ));

    }
}
