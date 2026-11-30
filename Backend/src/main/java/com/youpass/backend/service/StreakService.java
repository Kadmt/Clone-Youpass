package com.youpass.backend.service;

import com.youpass.backend.repository.SubmissionRepository;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDate;
import java.time.ZoneId;
import java.util.List;

@Service
public class StreakService {
    private static final ZoneId VIETNAM = ZoneId.of("Asia/Ho_Chi_Minh");
    private final SubmissionRepository submissions;
    private final String legacyZone;

    public StreakService(SubmissionRepository submissions,
                         @Value("${app.streak.legacy-time-zone:Asia/Ho_Chi_Minh}") String legacyZone) {
        this.submissions = submissions;
        this.legacyZone = ZoneId.of(legacyZone).getId();
    }

    public record Summary(int currentStreak, int longestStreak, LocalDate lastActivityDate, boolean activeToday) {}

    @Transactional(readOnly = true)
    public Summary get(long userId) {
        LocalDate today = LocalDate.now(VIETNAM);
        return summarize(submissions.findStreakDays(userId, legacyZone), today);
    }

    // The repository supplies distinct dates in descending order.
    static Summary summarize(List<LocalDate> days, LocalDate today) {
        LocalDate latest = null;
        LocalDate previous = null;
        int run = 0;
        int current = 0;
        int longest = 0;
        boolean currentRun = false;

        for (LocalDate day : days) {
            if (day.isAfter(today)) continue;
            if (latest == null) {
                latest = day;
                currentRun = !day.isBefore(today.minusDays(1));
            } else if (!day.equals(previous.minusDays(1))) {
                currentRun = false;
                run = 0;
            }
            run++;
            longest = Math.max(longest, run);
            if (currentRun) current = run;
            previous = day;
        }
        return new Summary(current, longest, latest, today.equals(latest));
    }
}
