package com.youpass.backend.controller;


import com.youpass.backend.dto.response.*;
import com.youpass.backend.dto.response.listening.ListeningTestGroupDetailDto;
import com.youpass.backend.dto.response.listening.ListeningTrackDto;
import com.youpass.backend.security.CustomUserDetails;
import com.youpass.backend.service.ListeningService;
import com.youpass.backend.service.TestGroupService;
import com.youpass.backend.service.SubmissionService;
import com.youpass.backend.service.exam.ExamAttemptService;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.*;

import java.util.List;

@RestController
@RequestMapping("/api/listening")
public class ListeningController {

    @Autowired
    private TestGroupService testGroupService;

    @Autowired
    private ListeningService listeningService;

    @Autowired
    private ExamAttemptService attempts;

    @Autowired
    private SubmissionService submissions;

    @GetMapping("/public/tracks")
    public ResponseEntity<List<ListeningTrackDto>> getAllListeningTracks() {
        return ResponseEntity.ok(attempts.catalogue("listening").stream()
                .map(item -> ListeningTrackDto.builder().id(item.id()).title(item.title()).build()).toList());
    }

    @GetMapping("/auth/tracks/{id}")
    public ResponseEntity<ListeningTrackDto> getListeningTrackDetail(@PathVariable Long id) {
        return ResponseEntity.ok(track(attempts.currentSingle("listening",id)));
    }

    @PostMapping("/auth/tracks/{id}/submit")
    public ResponseEntity<ExamAttemptService.Result> submit(
            @PathVariable Long id,
            @RequestParam(required=false) Long attemptId,
            @AuthenticationPrincipal CustomUserDetails user,
            @RequestBody ExamAttemptService.SubmissionRequest request) {
        return ResponseEntity.ok(attempts.submitSingle("listening",id,attemptId,user.getId(),request));
    }

    @GetMapping("/auth/submissions")
    public ResponseEntity<List<SubmissionHistoryDto>> getSubmissionList(@AuthenticationPrincipal CustomUserDetails user,
            @RequestParam(required=false) Long cursor) {
        return SubmissionController.historyResponse(submissions.history(user.getId(),"listening",cursor));
    }

    @GetMapping("/auth/submissions/{id}")
    public ResponseEntity<?> getSubmissionReview(@PathVariable Long id, @AuthenticationPrincipal CustomUserDetails user) {
        var review = attempts.reviewBySubmission(id,user.getId(),"listening");
        return ResponseEntity.ok(review == null ? listeningService.getOneListeningSubmissionResult(id,user.getId()) : review);
    }

    @GetMapping("/public/test-groups")
    public ResponseEntity<List<TestGroupDto>> getAllListeningTestGroups() {
        return ResponseEntity.ok(testGroupService.getAllListeningFullTest());
    }

    @GetMapping("/auth/test-groups/{testGroupId}/tracks")
    public ResponseEntity<ListeningTestGroupDetailDto> getOneListeningFullTestDetail(@PathVariable Long testGroupId) {
        var group = attempts.currentFull("listening",testGroupId);
        return ResponseEntity.ok(ListeningTestGroupDetailDto.builder().testGroupId(testGroupId).title(group.title()).mockTimeLimitSeconds(group.mockTimeLimitSeconds())
                .tracks(group.items().stream().map(this::track).toList()).build());
    }

    private ListeningTrackDto track(ExamAttemptService.Item item) {
        var content = item.content();
        return ListeningTrackDto.builder().id(item.resourceId()).title(content.path("title").asText(null))
                .audioUrl(content.path("audioUrl").asText(null)).orderIndex(content.path("orderIndex").longValue())
                .questions(ExamQuestionViews.questions(content)).build();
    }
}
