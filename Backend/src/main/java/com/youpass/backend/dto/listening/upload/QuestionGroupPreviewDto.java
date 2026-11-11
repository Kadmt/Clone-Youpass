package com.youpass.backend.dto.listening.upload;

import com.youpass.backend.dto.reading.upload.QuestionPreviewDto;
import com.youpass.backend.enums.ListeningQuestionType;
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
    private ListeningQuestionType groupType;
    private String instruction;
    private String sharedContent;
    @Builder.Default
    private List<QuestionPreviewDto> questions = new ArrayList<>();
}



