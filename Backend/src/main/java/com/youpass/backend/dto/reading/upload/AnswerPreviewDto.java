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
    private String explanation; // cần đào sâu hơn (expect là: trỏ đến tìm phần nội dung liên quan trong script )
    private String quoteInPassage;
    private String transcriptReference;
    private String paragraphReference;
}
