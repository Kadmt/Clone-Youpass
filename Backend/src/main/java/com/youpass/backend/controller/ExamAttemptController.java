package com.youpass.backend.controller;

import com.youpass.backend.security.CustomUserDetails;
import com.youpass.backend.service.exam.ExamAttemptService;
import lombok.RequiredArgsConstructor;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.*;
import java.util.List;

@RestController
@RequestMapping("/api")
@RequiredArgsConstructor
public class ExamAttemptController {
    private final ExamAttemptService attempts;

    @PostMapping("/reading/auth/passages/{id}/attempts")
    public ExamAttemptService.Progress startReading(@PathVariable long id, @RequestParam(required=false) Long replaceAttemptId,
            @RequestBody(required=false) ExamAttemptService.StartOptions options, @AuthenticationPrincipal CustomUserDetails user) {
        return attempts.startSingle("reading",id,user.getId(),replaceAttemptId,options);
    }

    @PostMapping("/listening/auth/tracks/{id}/attempts")
    public ExamAttemptService.Progress startListening(@PathVariable long id, @RequestParam(required=false) Long replaceAttemptId,
            @RequestBody(required=false) ExamAttemptService.StartOptions options, @AuthenticationPrincipal CustomUserDetails user) {
        return attempts.startSingle("listening",id,user.getId(),replaceAttemptId,options);
    }

    @PostMapping("/exams/auth/groups/{id}/attempts")
    public ExamAttemptService.Progress startFull(@PathVariable long id, @RequestParam(required=false) Long replaceAttemptId,
            @RequestBody(required=false) ExamAttemptService.StartOptions options, @AuthenticationPrincipal CustomUserDetails user) {
        return attempts.startFull(id,user.getId(),replaceAttemptId,options);
    }

    @GetMapping("/exams/auth/attempts")
    public List<ExamAttemptService.AttemptSummary> list(
            @RequestParam(defaultValue = "IN_PROGRESS") String status,
            @AuthenticationPrincipal CustomUserDetails user) {
        if (!"IN_PROGRESS".equals(status)) {
            throw new IllegalArgumentException("Danh sách lượt đang làm chỉ hỗ trợ trạng thái IN_PROGRESS.");
        }
        return attempts.inProgress(user.getId());
    }

    @GetMapping("/exams/auth/attempts/{id}")
    public ExamAttemptService.Progress status(@PathVariable long id, @AuthenticationPrincipal CustomUserDetails user) {
        return attempts.status(id,user.getId());
    }

    @PutMapping("/exams/auth/attempts/{id}/answers")
    public ExamAttemptService.Progress save(@PathVariable long id, @AuthenticationPrincipal CustomUserDetails user,
                                            @RequestBody ExamAttemptService.Draft request) {
        return attempts.save(id,user.getId(),request);
    }

    @PostMapping("/exams/auth/attempts/{id}/submit")
    public ExamAttemptService.Result submit(@PathVariable long id, @AuthenticationPrincipal CustomUserDetails user,
                                            @RequestBody ExamAttemptService.SubmissionRequest request) {
        return attempts.submit(id,user.getId(),request);
    }

    @GetMapping("/exams/auth/submissions/{id}")
    public ExamAttemptService.Review review(@PathVariable long id, @AuthenticationPrincipal CustomUserDetails user) {
        return attempts.reviewBySubmission(id,user.getId());
    }
}
