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

    String EVENT_TIME = "coalesce(received_at, timezone(:legacyZone, legacy_created_at))";
    String EVENT_DATE = "cast(timezone('Asia/Ho_Chi_Minh',"+EVENT_TIME+") as date)";
    @Query(value = "select distinct "+EVENT_DATE+" as activity_date from learning_events where user_id=:userId "
            +"and (received_at is not null or legacy_created_at is not null) order by activity_date desc", nativeQuery = true)
    List<LocalDate> findStreakDays(long userId, String legacyZone);

    interface DayEvent {
        String getType();
        String getId();
        String getSkill();
        String getTitle();
        Integer getCardCount();
        java.time.Instant getOccurredAt();
    }
    @Query(value = "select event_type as type,event_id as id,skill,title,card_count as \"cardCount\","
            +EVENT_TIME+" as \"occurredAt\" from learning_events where user_id=:userId and "+EVENT_DATE
            +"=:day order by \"occurredAt\",event_type,event_id",nativeQuery=true)
    List<DayEvent> dayEvents(long userId,String legacyZone,LocalDate day);
}
