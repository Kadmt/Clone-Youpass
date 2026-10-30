package com.youpass.backend.controller;

import com.youpass.backend.dto.request.SubmitAnswersRequest;
import com.youpass.backend.dto.response.*;
import com.youpass.backend.dto.response.reading.*;
import com.youpass.backend.service.reading.ReadingService;
import com.youpass.backend.service.TestGroupService;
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

    @GetMapping("/public/passages")
    public ResponseEntity<List<PassageListDto>> getAllPassages() {
        return ResponseEntity.ok(readingService.getAllPassages());
    }

    @GetMapping("/auth/passage/{id}")
    public ResponseEntity<PassageDetailDto> getPassageDetail(@PathVariable Long id) {
        return ResponseEntity.ok(readingService.getPassageDetail(id));
    }

    @PostMapping("/auth/passage/{id}/submit")
    public ResponseEntity<SubmissionReadingResultDto> submit(
            @PathVariable Long id,
            @RequestParam Long userId,
            @RequestBody SubmitAnswersRequest request) {
        SubmissionReadingResultDto result = readingService.submitAnswers(userId, id, request);
        return ResponseEntity.ok(result);
    }

    @GetMapping({"/auth/passages/submissions/{id}", "/auth/passages/submission/{id}"})
    public ResponseEntity<ReadingPassageReviewDto> getSubmissionReview(@PathVariable Long id) {
        ReadingPassageReviewDto result = readingService.getSubmissionReview(id);
        return ResponseEntity.ok(result);
    }

    @GetMapping("/public/test-groups")
    public ResponseEntity<List<TestGroupDto>> getAllReadingTestGroups() {
        List<TestGroupDto> result = testGroupService.getAllReadingFullTest();
        return ResponseEntity.ok(result);
    }

    @GetMapping("/auth/test-groups/{testGroupId}/passages")
    public ResponseEntity<ReadingTestGroupDetailDto> getTestGroupPassages(@PathVariable Long testGroupId) {
        ReadingTestGroupDetailDto result = readingService.getFullTest(testGroupId);
        return ResponseEntity.ok(result);
    }
}
