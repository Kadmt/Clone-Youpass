package com.youpass.backend.controller;

import com.youpass.backend.dto.response.*;
import com.youpass.backend.dto.response.reading.*;
import com.youpass.backend.service.reading.ReadingService;
import com.youpass.backend.service.TestGroupService;
import com.youpass.backend.security.CustomUserDetails;
import com.youpass.backend.service.exam.ExamAttemptService;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

import java.util.List;

@RestController
@RequestMapping("/api/reading")
public class ReadingController {

    @Autowired
    private ReadingService readingService;

    @Autowired
    private TestGroupService testGroupService;

    @Autowired
    private ExamAttemptService attempts;

    @GetMapping("/public/passages")
    public ResponseEntity<List<PassageListDto>> getAllPassages() {
        return ResponseEntity.ok(attempts.catalogue("reading").stream()
                .map(item -> PassageListDto.builder().id(item.id()).title(item.title()).build()).toList());
    }

    @GetMapping("/auth/passage/{id}")
    public ResponseEntity<PassageDetailDto> getPassageDetail(@PathVariable Long id) {
        return ResponseEntity.ok(passage(attempts.currentSingle("reading",id)));
    }

    @PostMapping("/auth/passage/{id}/submit")
    public ResponseEntity<ExamAttemptService.Result> submit(
            @PathVariable Long id,
            @RequestParam(required=false) Long attemptId,
            @AuthenticationPrincipal CustomUserDetails user,
            @RequestBody ExamAttemptService.SubmissionRequest request) {
        return ResponseEntity.ok(attempts.submitSingle("reading",id,attemptId,user.getId(),request));
    }

    @GetMapping({"/auth/passages/submissions/{id}", "/auth/passages/submission/{id}"})
    public ResponseEntity<?> getSubmissionReview(@PathVariable Long id, @AuthenticationPrincipal CustomUserDetails user) {
        var review = attempts.reviewBySubmission(id,user.getId(),"reading");
        return ResponseEntity.ok(review == null ? readingService.getSubmissionReview(id,user.getId()) : review);
    }

    @GetMapping("/public/test-groups")
    public ResponseEntity<List<TestGroupDto>> getAllReadingTestGroups() {
        List<TestGroupDto> result = testGroupService.getAllReadingFullTest();
        return ResponseEntity.ok(result);
    }

    @GetMapping("/auth/test-groups/{testGroupId}/passages")
    public ResponseEntity<ReadingTestGroupDetailDto> getTestGroupPassages(@PathVariable Long testGroupId) {
        var group = attempts.currentFull("reading",testGroupId);
        return ResponseEntity.ok(ReadingTestGroupDetailDto.builder().testGroupId(testGroupId).title(group.title()).mockTimeLimitSeconds(group.mockTimeLimitSeconds())
                .passages(group.items().stream().map(this::passage).toList()).build());
    }

    private PassageDetailDto passage(ExamAttemptService.Item item) {
        var content = item.content();
        return PassageDetailDto.builder().id(item.resourceId()).title(content.path("title").asText(null))
                .content(content.path("content").asText(null)).questions(ExamQuestionViews.questions(content)).build();
    }
}
