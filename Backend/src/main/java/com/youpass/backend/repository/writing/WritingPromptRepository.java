package com.youpass.backend.repository.writing;

import com.youpass.backend.entity.WritingPrompt;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.stereotype.Repository;

import java.util.List;
import java.util.Optional;

@Repository
public interface WritingPromptRepository extends JpaRepository<WritingPrompt, Long> {
    @Query(value = "select * from writing_prompts where retired_at is null", nativeQuery = true)
    List<WritingPrompt> findAvailable();

    @Query(value = "select * from writing_prompts where id=:id and retired_at is null", nativeQuery = true)
    Optional<WritingPrompt> findAvailableById(long id);

    @Query(value = "select * from writing_prompts where id=:id and retired_at is null for update", nativeQuery = true)
    Optional<WritingPrompt> lockAvailableById(long id);

    @Modifying
    @Query(value = """
            update writing_prompts set retired_at=clock_timestamp(),retired_by=:admin,retirement_reason=:reason
            where id=:id and retired_at is null
            """, nativeQuery = true)
    int retire(long id, String admin, String reason);
}
