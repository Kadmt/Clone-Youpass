package com.youpass.backend.service;

import com.youpass.backend.dto.response.*;
import com.youpass.backend.dto.response.listening.*;
import com.youpass.backend.entity.*;
import com.youpass.backend.exception.business.ResourceNotFoundException;
import com.youpass.backend.repository.SubmissionRepository;
import com.youpass.backend.repository.listening.ListeningTrackRepository;
import com.youpass.backend.common.utils.ScoringService;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;


import java.util.*;

@Service
@Transactional(readOnly = true)
@RequiredArgsConstructor  // lombok tự sinh các contructor cho field final --> constructor injection
public class ListeningService {

    private final ListeningTrackRepository listeningTrackRepository;   // injected fields bất biến an toàn tuyệt đối

    private final SubmissionRepository submissionRepository;

    private final  ScoringService scoringService;


    public ListeningTrackReviewDto getOneListeningSubmissionResult(Long submissionId, Long userId) {
        Submission submission = submissionRepository.findByIdAndUserId(submissionId,userId)
                .orElseThrow(() -> new ResourceNotFoundException("Can not find submission with Id: " + submissionId));

        if (!"listening".equalsIgnoreCase(submission.getSkillType())) {
            throw new IllegalArgumentException("Submission is not a listening test (skillType: " + submission.getSkillType() + ")");
        }

        ListeningTrack listeningTrack = listeningTrackRepository.findById(submission.getReferenceId())
                .orElseThrow(() -> new ResourceNotFoundException("Can not find listening track with Id: " + submission.getReferenceId()));

        Map<Long, String> userAnswers = scoringService.parseAnswerData(submission.getAnswerData());
        List<ListeningQuestion> questions = listeningTrack.getQuestions();
        List<QuestionReviewDetailDto> questionReviews = scoringService.buildReviewDetails(questions, userAnswers);

        return ListeningTrackReviewDto.builder()
                .submissionId(submission.getId())
                .trackId(listeningTrack.getId())
                .title(listeningTrack.getTitle())
                .audioUrl(listeningTrack.getAudioUrl())
                .transcript(listeningTrack.getTranscript())
                .score(submission.getScore())
                .totalQuestions(questions != null ? questions.size() : 0)
                .duration(submission.getDuration())
                .createdAt(submission.getCreatedAt())
                .questions(questionReviews)
                .build();
    }
}
