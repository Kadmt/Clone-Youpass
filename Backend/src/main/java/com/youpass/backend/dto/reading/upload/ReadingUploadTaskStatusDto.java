package com.youpass.backend.dto.reading.upload;

import com.youpass.backend.enums.TaskStatus;
import lombok.*;

@Getter
@Setter
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class ReadingUploadTaskStatusDto {
    private String taskId;
    private TaskStatus status;
    private Integer progress;
    private String currentStep;
    private String errorMessage;
    private ReadingUploadPreviewDto previewData;
}
