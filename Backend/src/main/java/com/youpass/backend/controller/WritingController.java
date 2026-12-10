package com.youpass.backend.controller;

import com.youpass.backend.dto.request.SubmitWritingRequest;
import com.youpass.backend.dto.response.writing.SubmissionWritingListDto;
import com.youpass.backend.dto.response.writing.WritingDetailDto;
import com.youpass.backend.dto.response.writing.WritingFeedbackDetailDto;
import com.youpass.backend.dto.response.writing.WritingListDto;
import com.youpass.backend.dto.response.writing.WritingSubmissionStatusDto;
import com.youpass.backend.security.CustomUserDetails;
import com.youpass.backend.service.writing.WritingService;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.ai.model.google.genai.autoconfigure.embedding.GoogleGenAiTextEmbeddingProperties;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.*;

import java.util.List;

@RestController
@RequestMapping("/api/writing")
@RequiredArgsConstructor
public class WritingController {

    private final WritingService writingService;
    private final com.youpass.backend.service.SubmissionService submissions;

    @GetMapping("/public/prompts")
    public ResponseEntity<List<WritingListDto>> getAllWritingPrompts() {
        return ResponseEntity.ok(writingService.getAllWritingPrompt());
    }

    @GetMapping("/auth/prompts/{id}")
    public ResponseEntity<WritingDetailDto> getOneWritingPrompt(@PathVariable Long id) {
        return ResponseEntity.ok(writingService.getOneWritingPrompt(id));
    }

    @PostMapping("/auth/prompts/{id}/submit")
    public ResponseEntity<WritingSubmissionStatusDto> submitEssay(
            @AuthenticationPrincipal CustomUserDetails userDetails,
            @PathVariable Long id,
            @Valid @RequestBody SubmitWritingRequest request) {
        WritingSubmissionStatusDto response = writingService.submitWritingEssay(userDetails.getId(), id, request);
        return ResponseEntity.status(HttpStatus.ACCEPTED).body(response);
    }

    public record RetryRequest(@jakarta.validation.constraints.NotNull java.util.UUID requestId) {}

    @PostMapping("/auth/submissions/{id}/retry")
    public ResponseEntity<WritingSubmissionStatusDto> retry(@AuthenticationPrincipal CustomUserDetails user,
            @PathVariable long id, @Valid @RequestBody RetryRequest request) {
        return ResponseEntity.accepted().body(writingService.retry(user.getId(),id,request.requestId()));
    }

    @GetMapping("/auth/submissions/{id}")
    public ResponseEntity<WritingFeedbackDetailDto> getSubmissionDetail(
            @AuthenticationPrincipal CustomUserDetails userDetails,
            @PathVariable Long id) {
        return ResponseEntity.ok(writingService.getWritingSubmissionDetail(userDetails.getId(), id));
    }

    @GetMapping("/auth/submissions")
    public ResponseEntity<List<SubmissionWritingListDto>> getAllSubmissionHistory(
            @AuthenticationPrincipal CustomUserDetails userDetails, @RequestParam(required=false) Long cursor) {
        return SubmissionController.historyResponse(submissions.writingHistory(userDetails.getId(),cursor));
    }

}
