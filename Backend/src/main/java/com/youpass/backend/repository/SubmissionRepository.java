package com.youpass.backend.repository;

import com.youpass.backend.entity.Submission;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.stereotype.Repository;

import java.util.List;
import java.util.Optional;
import java.time.LocalDate;

@Repository
public interface SubmissionRepository extends JpaRepository<Submission, Long> {
    List<Submission> findByUserId(Long userId);
    List<Submission> findByUserIdAndSkillType(Long userId, String skillType);
    Optional<Submission> findByIdAndUserId(Long id, Long userId);

    @Query(value = """
            select distinct cast(timezone('Asia/Ho_Chi_Minh',
                coalesce(streak_received_at, timezone(:legacyZone, created_at))) as date) as activity_date
            from submissions
            where user_id = :userId and skill_type in ('reading', 'listening', 'writing')
                and (streak_received_at is not null or created_at is not null)
            order by activity_date desc
            """, nativeQuery = true)
    List<LocalDate> findStreakDays(long userId, String legacyZone);
}
