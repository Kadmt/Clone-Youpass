package com.youpass.backend.controller;

import com.youpass.backend.dto.response.SubmissionHistoryDto;
import com.youpass.backend.security.CustomUserDetails;
import com.youpass.backend.service.SubmissionService;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.*;

import java.util.List;

@RestController
@RequiredArgsConstructor
@RequestMapping("/api/submissions")
public class SubmissionController {
    private final SubmissionService submissions;

    @GetMapping
    public ResponseEntity<List<SubmissionHistoryDto>> getSubmissions(@AuthenticationPrincipal CustomUserDetails user,
            @RequestParam(required=false) String skillType, @RequestParam(required=false) Long cursor) {
        return historyResponse(submissions.history(user.getId(),skillType,cursor));
    }

    static <T> ResponseEntity<List<T>> historyResponse(SubmissionService.Page<T> page) {
        var response = ResponseEntity.ok();
        if (page.nextCursor() != null) response.header("X-Next-Cursor",page.nextCursor().toString());
        return response.body(page.items());
    }
}
