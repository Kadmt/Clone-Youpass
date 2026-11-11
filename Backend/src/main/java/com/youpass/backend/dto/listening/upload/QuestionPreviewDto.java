package com.youpass.backend.dto.listening.upload;
import com.youpass.backend.enums.ReadingQuestionType;
import lombok.*;

@Getter
@Setter
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class QuestionPreviewDto {
    private Integer questionNumber;
    private String questionText;
    private ReadingQuestionType questionType;
    private String optionsJson;
    private AnswerPreviewDto answer;
    private Boolean needsAdminReview;
    private String warningMessage;
}


