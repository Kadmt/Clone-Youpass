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
    public record Calendar(LocalDate startDate,LocalDate today,String timeZone,int currentStreak,
                           int activeDayCount,List<LocalDate> activeDays) {}

    @Transactional(readOnly=true)
    public Calendar calendar(long userId) {
        LocalDate today = LocalDate.now(VIETNAM);
        LocalDate start = today.with(java.time.DayOfWeek.MONDAY).minusWeeks(11);
        var days = submissions.findStreakDays(userId,legacyZone);
        var active = days.stream().filter(d -> !d.isBefore(start) && !d.isAfter(today)).toList();
        return new Calendar(start,today,VIETNAM.getId(),summarize(days,today).currentStreak(),active.size(),active);
    }

    public List<SubmissionRepository.DayEvent> events(long userId,LocalDate day) {
        return submissions.dayEvents(userId,legacyZone,day);
    }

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
