package com.youpass.backend.controller;


import com.youpass.backend.security.CustomUserDetails;
import com.youpass.backend.service.StreakService;
import lombok.RequiredArgsConstructor;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequiredArgsConstructor
public class StreakController {
    private final StreakService streaks;

    @GetMapping("/api/streak")
    public StreakService.Summary get(@AuthenticationPrincipal CustomUserDetails user) {
        return streaks.get(user.getId());
    }
}
