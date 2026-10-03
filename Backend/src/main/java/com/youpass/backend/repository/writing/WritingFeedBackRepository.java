package com.youpass.backend.repository.writing;

import com.youpass.backend.entity.WritingFeedback;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;

import java.util.List;
import java.util.Optional;

@Repository
public interface WritingFeedBackRepository extends JpaRepository<WritingFeedback, Long> {
    Optional<WritingFeedback> findBySubmissionId(Long submissionId);
    List<WritingFeedback> findAllBySubmissionIdIn(List<Long> ids);

}
