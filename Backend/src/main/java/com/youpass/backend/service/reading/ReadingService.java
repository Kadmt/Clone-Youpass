package com.youpass.backend.service.reading;

import com.youpass.backend.common.utils.ScoringService;
import com.youpass.backend.dto.response.reading.*;
import com.youpass.backend.entity.*;
import lombok.RequiredArgsConstructor;
import com.youpass.backend.dto.response.*;
import com.youpass.backend.exception.business.ResourceNotFoundException;
import com.youpass.backend.repository.SubmissionRepository;
import com.youpass.backend.repository.reading.ReadingPassageRepository;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;
import java.util.Map;

@Service
@Transactional(readOnly = true)
@RequiredArgsConstructor
public class ReadingService {
    private final ReadingPassageRepository passageRepository;

    private final SubmissionRepository submissionRepository;

    private final ScoringService scoringService;

    public ReadingPassageReviewDto getSubmissionReview(Long submissionId, Long userId) {
        Submission submission = submissionRepository.findByIdAndUserId(submissionId,userId)
                .orElseThrow(() -> new ResourceNotFoundException("Submission not found with id: " + submissionId));

        if (!"reading".equalsIgnoreCase(submission.getSkillType())) {
            throw new IllegalArgumentException("Submission is not a reading test (skillType: " + submission.getSkillType() + ")");
        }

        ReadingPassage passage = passageRepository.findById(submission.getReferenceId())
                .orElseThrow(() -> new ResourceNotFoundException("Passage not found with id: " + submission.getReferenceId()));

        Map<Long, String> userAnswers = scoringService.parseAnswerData(submission.getAnswerData());
        List<ReadingQuestion> questions = passage.getQuestions();
        List<QuestionReviewDetailDto> questionReviews = scoringService.buildReviewDetails(questions, userAnswers);

        return ReadingPassageReviewDto.builder()
                .submissionId(submission.getId())
                .passageId(passage.getId())
                .title(passage.getTitle())
                .content(passage.getContent())
                .score(submission.getScore())
                .totalQuestions(questions != null ? questions.size() : 0)
                .duration(submission.getDuration())
                .createdAt(submission.getCreatedAt())
                .questions(questionReviews)
                .build();
    }
}
