package com.youpass.backend.dto.response.writing;

import com.youpass.backend.enums.SubmissionStatus;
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
public class WritingSubmissionStatusDto {
    private Long submissionId;
    private SubmissionStatus status;
    private String message;
    private LocalDateTime createdAt;
}
