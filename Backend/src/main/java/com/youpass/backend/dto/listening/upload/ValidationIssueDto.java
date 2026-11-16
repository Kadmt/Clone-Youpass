package com.youpass.backend.dto.listening.upload;

import com.youpass.backend.enums.SeverityLevel;
import lombok.*;

@Getter
@Setter
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class ValidationIssueDto {
    private String code;
    private SeverityLevel severity;
    private String fieldPath;
    private String message;
}
