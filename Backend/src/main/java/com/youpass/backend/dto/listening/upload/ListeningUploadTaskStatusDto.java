package com.youpass.backend.dto.listening.upload;

import com.youpass.backend.enums.TaskStatus;
import lombok.*;

@Getter
@Setter
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class ListeningUploadTaskStatusDto {

    private String taskId;
    private TaskStatus status;
    private Integer progress;
    private String currentStep;
    private String errorMessage;
    private ListeningUploadPreviewDto previewData;

}
