package com.youpass.backend.controller;


import com.youpass.backend.dto.request.SubmitAnswersRequest;
import com.youpass.backend.dto.response.*;
import com.youpass.backend.dto.response.listening.ListeningTestGroupDetailDto;
import com.youpass.backend.dto.response.listening.ListeningTrackDto;
import com.youpass.backend.dto.response.listening.ListeningTrackReviewDto;
import com.youpass.backend.dto.response.listening.SubmissionListeningResultDto;
import com.youpass.backend.security.CustomUserDetails;
import com.youpass.backend.service.ListeningService;
import com.youpass.backend.service.TestGroupService;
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

    @GetMapping("/public/tracks")
    public ResponseEntity<List<ListeningTrackDto>> getAllListeningTracks() {
        return ResponseEntity.ok(listeningService.getAllListeningTracks());
    }

    @GetMapping("/auth/tracks/{id}")
    public ResponseEntity<ListeningTrackDto> getListeningTrackDetail(@PathVariable Long id) {
        return ResponseEntity.ok(listeningService.getListeningTrackDetail(id));
    }

    @PostMapping("/auth/tracks/{id}/submit")
    public ResponseEntity<SubmissionListeningResultDto> submit(
            @PathVariable Long id,
            @AuthenticationPrincipal CustomUserDetails userDetails,  // lấy trực tiếp từ token
            @RequestBody SubmitAnswersRequest request
            )
    {
        Long userId = userDetails.getId();
        return ResponseEntity.ok(listeningService.submitAnswers(userId, id, request));
    }

    @GetMapping("/auth/submissions")
    public ResponseEntity<List<SubmissionHistoryDto>> getSubmissionList(@RequestParam Long userId) {
        return ResponseEntity.ok(listeningService.getListeningSubmissionHistory(userId));
    }

    @GetMapping("/auth/submissions/{id}")
    public ResponseEntity<ListeningTrackReviewDto> getSubmissionReview(@PathVariable Long id) {
        return ResponseEntity.ok(listeningService.getOneListeningSubmissionResult(id));
    }

    @GetMapping("/public/test-groups")
    public ResponseEntity<List<TestGroupDto>> getAllListeningTestGroups() {
        return ResponseEntity.ok(testGroupService.getAllListeningFullTest());
    }

    @GetMapping("/auth/test-groups/{testGroupId}/tracks")
    public ResponseEntity<ListeningTestGroupDetailDto> getOneListeningFullTestDetail(@PathVariable Long testGroupId) {
        return ResponseEntity.ok(listeningService.getOneFullTestListening(testGroupId));
    }
}
