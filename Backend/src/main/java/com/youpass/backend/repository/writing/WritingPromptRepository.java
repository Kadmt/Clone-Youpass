package com.youpass.backend.repository.writing;

import com.youpass.backend.entity.WritingPrompt;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;

@Repository
public interface WritingPromptRepository extends JpaRepository<WritingPrompt, Long> {
}
