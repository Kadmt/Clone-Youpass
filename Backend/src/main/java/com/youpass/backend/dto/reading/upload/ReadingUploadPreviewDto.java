package com.youpass.backend.dto.reading.upload;

import lombok.*;

import java.util.ArrayList;
import java.util.List;

@Getter
@Setter
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class ReadingUploadPreviewDto {
    private String sourceTaskId;
    private String testTitle;
    private Boolean isSinglePart;
    private Long targetTestGroupId;
    private Integer totalQuestions;
    private Integer validCount;
    private Integer warningCount;
    private Integer errorCount;
    @Builder.Default
    private List<com.youpass.backend.dto.listening.upload.ValidationIssueDto> issues = new ArrayList<>();
    @Builder.Default
    private List<PassagePreviewDto> passages = new ArrayList<>();
}
