package com.youpass.backend.dto.response.writing;

import com.fasterxml.jackson.annotation.JsonIgnore;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

import java.util.List;

@Getter
@Setter
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class WritingEvaluationResult {
    private Double taskResponseScore;
    private Double coherenceScore;
    private Double lexicalScore;
    private Double grammarScore;
    @JsonIgnore
    private Double overallBand;
    private String taskResponseFeedback;
    private String coherenceFeedback;
    private String lexicalFeedback;
    private String grammarFeedback;
    private List<InlineErrorDto> inlineErrors;
    private String improvedSample;
}
