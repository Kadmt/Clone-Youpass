package com.youpass.backend.repository.reading;

import com.youpass.backend.entity.ReadingQuestionGroup;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;

import java.util.List;

@Repository
public interface ReadingQuestionGroupRepository extends JpaRepository<ReadingQuestionGroup, Long> {
    List<ReadingQuestionGroup> findByPassageIdOrderByOrderIndexAsc(Long passageId);
}
