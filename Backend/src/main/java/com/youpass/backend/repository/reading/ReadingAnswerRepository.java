package com.youpass.backend.repository.reading;

import com.youpass.backend.entity.ReadingAnswer;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;

import java.util.List;

@Repository
public interface ReadingAnswerRepository extends JpaRepository<ReadingAnswer, Long> {
    List<ReadingAnswer> findByQuestionId(Long questionId);
}
