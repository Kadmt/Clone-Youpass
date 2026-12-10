package com.youpass.backend.service.exam;

import lombok.RequiredArgsConstructor;
import org.springframework.scheduling.annotation.EnableScheduling;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

@Component
@EnableScheduling
@RequiredArgsConstructor
class AttemptExpiryJob {
    private final ExamAttemptService attempts;

    @Scheduled(fixedDelay = 1000)
    void collectExpiredAttempts() {
        attempts.submitExpiredBatch();
    }
}
