package com.youpass.backend.dto.listening.upload;

import lombok.*;

import java.util.ArrayList;
import java.util.List;

@Getter
@Setter
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class ListeningUploadPreviewDto {
    private String sourceTaskId;
    private String testTitle;
    private Boolean isSinglePart;
    private Long targetTestGroupId;
    private Integer mockTimeLimitSeconds;
    private Integer totalQuestions;
    private Integer validCount;
    private Integer warningCount;
    // Counts questions affected by ERROR issues, including group-level errors.
    private Integer errorCount;
    private Integer transcript_count;
    @Builder.Default
    private List<ListeningTrackPreviewDto> tracks = new ArrayList<>();
    @Builder.Default
    private List<ValidationIssueDto> issues = new ArrayList<>();
}



