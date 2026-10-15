package com.youpass.backend.dto.reading.upload;

import lombok.*;

@Getter
@Setter
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class AnswerPreviewDto {
    private String answerKey;
    private String normalizedAnswer;
    private String explanation;
    private String quoteInPassage;
    private String paragraphReference;
}
