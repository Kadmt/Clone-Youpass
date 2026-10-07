package com.youpass.backend.dto.response.writing;

import com.youpass.backend.enums.SubmissionStatus;
import com.youpass.backend.enums.WritingTaskNumber;
import com.youpass.backend.enums.WritingTaskType;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

import java.time.LocalDateTime;

@Getter
@Setter
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class SubmissionWritingListDto {
    private Long id;
    private String title;
    private WritingTaskNumber taskNumber;
    private WritingTaskType taskType;
    private Integer duration;
    private Double score;
    private SubmissionStatus status;
    private LocalDateTime createdAt;
}
