package com.youpass.backend.dto.listening.upload;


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
