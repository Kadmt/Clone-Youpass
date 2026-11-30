package com.youpass.backend.service;


import com.youpass.backend.dto.response.SubmissionHistoryDto;
import com.youpass.backend.entity.ListeningTrack;
import com.youpass.backend.entity.ReadingPassage;
import com.youpass.backend.entity.Submission;
import com.youpass.backend.entity.WritingPrompt;
import com.youpass.backend.repository.SubmissionRepository;
import com.youpass.backend.repository.listening.ListeningTrackRepository;
import com.youpass.backend.repository.reading.ReadingPassageRepository;
import com.youpass.backend.repository.writing.WritingPromptRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;

@Service
@RequiredArgsConstructor // tạo constructor chứa các field được đánh dấu final
public class SubmissionService {
    private final SubmissionRepository submissionRepository;

    private final ReadingPassageRepository readingPassageRepository;

    private final WritingPromptRepository writingPromptRepository;

    private final ListeningTrackRepository listeningTrackRepository;
    private final org.springframework.jdbc.core.JdbcTemplate db;

    // lấy danh sách các submission theo skillType
    public List<SubmissionHistoryDto> getAllSubmissions(Long userId, String skillType) {
        List<Submission> submissionList = (skillType == null) ? submissionRepository.findByUserId(userId) : submissionRepository.findByUserIdAndSkillType(userId, skillType);
        List<SubmissionHistoryDto> result = new ArrayList<>();

        // lấy title cho Reading
        List<Long> readingIds = submissionList.stream().filter(s -> s.getAttemptId() == null && "reading".equalsIgnoreCase(s.getSkillType()))
                .map(Submission::getReferenceId)
                .distinct()
                .toList();
        Map<Long, String> readingTitle = readingPassageRepository.findAllById(readingIds)
                .stream().collect(Collectors.toMap(ReadingPassage::getId, ReadingPassage::getTitle));

        // lấy title cho Listening
        List<Long> listeningIds = submissionList.stream().filter(s -> s.getAttemptId() == null && "listening".equalsIgnoreCase(s.getSkillType()))
                .map(Submission::getReferenceId)
                .distinct()
                .toList();
        Map<Long, String> listeningTitles = listeningTrackRepository.findAllById(listeningIds)
                .stream().collect(Collectors.toMap(ListeningTrack::getId, ListeningTrack::getTitle));

        // Lấy title cho writing
        List<Long> writingIds = submissionList.stream().filter(s -> "writing".equalsIgnoreCase(s.getSkillType()))
                .map(Submission::getReferenceId)
                .distinct()
                .toList();
        Map<Long, String> writingTitles = writingPromptRepository.findAllById(writingIds)
                .stream().collect(Collectors.toMap(WritingPrompt::getId, WritingPrompt::getTitle));


        Map<Long,String> attemptTitles = new HashMap<>();
        db.query("select id,title from exam_attempts where user_id=? and status='SUBMITTED'",
                (org.springframework.jdbc.core.RowCallbackHandler) rs -> attemptTitles.put(rs.getLong("id"),rs.getString("title")),userId);

        for (Submission submission : submissionList) {
            Long referenceId = submission.getReferenceId();

            String title = submission.getAttemptId() != null ? attemptTitles.get(submission.getAttemptId()) : switch (submission.getSkillType().toLowerCase()) {
                case "reading" -> readingTitle.getOrDefault(referenceId, "Unknown");
                case "listening" -> listeningTitles.getOrDefault(referenceId, "Unknown");
                case "writing" -> writingTitles.getOrDefault(referenceId, "Unknowns");
                default -> "Unknown";
            };
            result.add(SubmissionHistoryDto.builder()
                    .id(submission.getId())
                    .createdAt(submission.getCreatedAt())
                    .score(submission.getScore())
                    .duration(submission.getDuration())
                    .skillType(submission.getSkillType())
                    .title(title)
                    .build());

        }
        return result;

    }
}


