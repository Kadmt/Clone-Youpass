package com.youpass.backend.dto.response;


import com.youpass.backend.enums.WritingTaskNumber;
import com.youpass.backend.enums.WritingTaskType;
import lombok.Builder;
import lombok.Getter;

import java.time.LocalDateTime;

@Getter
@Builder
public class SubmissionWritingListDto {
    private Long id;
    private String title;
    private WritingTaskNumber taskNumber;
    private WritingTaskType taskType;
    private Integer duration;
    private Double score;
    private LocalDateTime createdAt;

}
