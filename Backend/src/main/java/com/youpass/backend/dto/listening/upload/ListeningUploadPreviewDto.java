package com.youpass.backend.dto.listening.upload;

import com.youpass.backend.dto.reading.upload.PassagePreviewDto;
import lombok.*;

import java.util.ArrayList;
import java.util.List;

@Getter
@Setter
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class ListeningUploadPreviewDto {
    private String testTitle;
    private Boolean isSinglePart;
    private Long targetTestGroupId;
    private Integer totalQuestions;
    private Integer validCount;
    private Integer warningCount;
    @Builder.Default
    private List<ListeningTrackPreviewDto> passages = new ArrayList<>();
}



