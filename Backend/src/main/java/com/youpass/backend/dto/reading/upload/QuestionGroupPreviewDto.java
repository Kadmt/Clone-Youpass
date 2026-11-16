package com.youpass.backend.dto.reading.upload;

import com.youpass.backend.enums.ReadingQuestionType;
import lombok.*;

import java.util.ArrayList;
import java.util.List;

@Getter
@Setter
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class QuestionGroupPreviewDto {
    private Integer orderIndex;
    private ReadingQuestionType groupType;
    private String instruction;
    private String sharedContent;
    private String imageUrl;
    @Builder.Default
    private List<QuestionPreviewDto> questions = new ArrayList<>();
}
