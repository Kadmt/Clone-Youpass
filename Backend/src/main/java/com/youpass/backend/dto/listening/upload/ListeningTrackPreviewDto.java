package com.youpass.backend.dto.listening.upload;

import com.youpass.backend.dto.reading.upload.QuestionGroupPreviewDto;
import lombok.*;

import java.util.ArrayList;
import java.util.List;

@Getter
@Setter
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class ListeningTrackPreviewDto {
    private Integer orderIndex;
    private String title;
    private String audioUrl;
    private String transcript;
    @Builder.Default
    private List<QuestionGroupPreviewDto> questionGroups = new ArrayList<>();
}

