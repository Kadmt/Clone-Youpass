package com.youpass.backend.service;

import com.youpass.backend.dto.response.SubmissionWritingListDto;
import com.youpass.backend.dto.response.WritingDetailDto;
import com.youpass.backend.dto.response.WritingListDto;
import com.youpass.backend.entity.Submission;
import com.youpass.backend.entity.WritingFeedback;
import com.youpass.backend.entity.WritingPrompt;
import com.youpass.backend.enums.WritingTaskNumber;
import com.youpass.backend.exception.business.ResourceNotFoundException;
import com.youpass.backend.repository.SubmissionRepository;
import com.youpass.backend.repository.writing.WritingFeedBackRepository;
import com.youpass.backend.repository.writing.WritingPromptRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;

import java.util.*;

@Service
@RequiredArgsConstructor
public class WritingService {

    private final WritingPromptRepository writingPromptRepository;

    private final WritingFeedBackRepository writingFeedBackRepository;

    private final SubmissionRepository submissionRepository;

    // lấy toàn bộ các bài writing
    public List<WritingListDto> getAllWritingPrompt() {
        List<WritingPrompt> writingPrompts = writingPromptRepository.findAll();

        return writingPrompts.stream().map(prompt -> WritingListDto.builder()
                .id(prompt.getId())
                .title(prompt.getTitle())
                .type(prompt.getType())
                .taskNumber(prompt.getTaskNumber())
                .imageUrl(prompt.getTaskNumber() == WritingTaskNumber.TASK1 ? prompt.getImageUrl() : null)
                .build()).toList();

    }

    // làm 1 bài writing
    public WritingDetailDto getOneWritingPrompt(Long id) {
        WritingPrompt writingPrompt = writingPromptRepository.findById(id)
                .orElseThrow(() -> new ResourceNotFoundException("Can not find prompt wiht Id: "+ id));

        return WritingDetailDto.builder()
                .id(writingPrompt.getId())
                .title(writingPrompt.getTitle())
                .content(writingPrompt.getContent())
                .imageUrl(writingPrompt.getImageUrl())
                .build();
    }

    // lấy lịch sử của tất cả các bài writing
    public List<SubmissionWritingListDto> getAllWritingSubmission(Long userId) {
        List<Submission> allWritingSubmission = submissionRepository.findByUserIdAndSkillType(userId,"writing");
        if (allWritingSubmission.isEmpty()) {
            return Collections.emptyList();
        }

        List<Long> referenceIds = allWritingSubmission.stream()
                .map(Submission::getReferenceId)
                .distinct()  // tránh lặp
                .toList();

        List<Long> submissionIds = allWritingSubmission.stream()
                .map(Submission::getId)
                .toList();

        List<WritingPrompt> WritingList = writingPromptRepository.findAllById(referenceIds);

        Map<Long, WritingPrompt> promptWithId = new HashMap<>();
        for (WritingPrompt wp : WritingList) {
            promptWithId.put(wp.getId(), wp);
        }

        List<WritingFeedback> FeedbackList = writingFeedBackRepository.findAllBySubmissionIdIn(submissionIds);
        Map<Long, WritingFeedback> feedbackWithSubId = new HashMap<>();
        for (WritingFeedback fb : FeedbackList) {
            feedbackWithSubId.put(fb.getSubmission().getId(), fb);
        }

        return allWritingSubmission.stream().map(s -> {
            WritingPrompt wp = promptWithId.get(s.getReferenceId());
            WritingFeedback fb = feedbackWithSubId.get(s.getId());
            return SubmissionWritingListDto.builder()
                    .id(s.getId())
                    .taskNumber(wp != null ? wp.getTaskNumber() : null)
                    .taskType(wp != null ? wp.getType() : null)
                    .score(fb != null ? fb.getOverallBand() : null)
                    .title(wp != null ? wp.getTitle() : null)
                    .duration(s.getDuration())
                    .createdAt(s.getCreatedAt())
                    .build();
        }).toList();


    }
}
