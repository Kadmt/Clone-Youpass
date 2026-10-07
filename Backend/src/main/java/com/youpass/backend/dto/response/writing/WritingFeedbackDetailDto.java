package com.youpass.backend.dto.response.writing;

import com.youpass.backend.enums.SubmissionStatus;
import com.youpass.backend.enums.WritingTaskNumber;
import com.youpass.backend.enums.WritingTaskType;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

import java.time.LocalDateTime;
import java.util.List;

@Getter
@Setter
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class WritingFeedbackDetailDto {
    private Long submissionId;
    private SubmissionStatus status;
    private String promptTitle;
    private String promptContent;
    private WritingTaskNumber taskNumber;
    private WritingTaskType taskType;
    private String imageUrl;
    private String essay;

    private Double taskResponseScore;
    private Double coherenceScore;
    private Double lexicalScore;
    private Double grammarScore;
    private Double overallBand;

    private String taskResponseFeedback;
    private String coherenceFeedback;
    private String lexicalFeedback;
    private String grammarFeedback;

    private List<InlineErrorDto> inlineErrors;
    private String improvedSample;
    private Integer wordCount;
    private Integer duration;
    private LocalDateTime createdAt;
}
