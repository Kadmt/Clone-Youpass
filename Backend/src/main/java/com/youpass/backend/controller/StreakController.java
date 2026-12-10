package com.youpass.backend.controller;


import com.youpass.backend.security.CustomUserDetails;
import com.youpass.backend.service.StreakService;
import com.youpass.backend.repository.SubmissionRepository.DayEvent;
import java.time.LocalDate;
import java.util.List;
import org.springframework.web.bind.annotation.PathVariable;
import lombok.RequiredArgsConstructor;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequiredArgsConstructor
public class StreakController {
    private final StreakService streaks;

    @GetMapping("/api/activity/calendar")
    public StreakService.Calendar calendar(@AuthenticationPrincipal CustomUserDetails user) {
        return streaks.calendar(user.getId());
    }

    @GetMapping("/api/activity/days/{day}")
    public List<DayEvent> events(@AuthenticationPrincipal CustomUserDetails user, @PathVariable LocalDate day) {
        return streaks.events(user.getId(),day);
    }

    @GetMapping("/api/streak")
    public StreakService.Summary get(@AuthenticationPrincipal CustomUserDetails user) {
        return streaks.get(user.getId());
    }
}
