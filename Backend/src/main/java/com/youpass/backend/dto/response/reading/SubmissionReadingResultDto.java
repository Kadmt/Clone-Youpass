package com.youpass.backend.dto.response.reading;


import com.youpass.backend.dto.response.QuestionResultDto;
import lombok.Builder;
import lombok.Getter;

import java.util.List;

@Getter
@Builder
public class SubmissionReadingResultDto {
    private Long submissionId;
    private Long score;
    private Integer totalQuestions;
    private Integer duration;
    private List<QuestionResultDto> results;

}