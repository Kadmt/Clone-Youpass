package com.youpass.backend.dto.reading.upload;

import lombok.*;

import java.util.ArrayList;
import java.util.List;

@Getter
@Setter
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class PassagePreviewDto {
    private Integer orderIndex;
    private String title;
    private String content;
    @Builder.Default
    private List<QuestionGroupPreviewDto> questionGroups = new ArrayList<>();
}
