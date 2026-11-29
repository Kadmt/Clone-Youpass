package com.youpass.backend.service.exam;

import com.youpass.backend.dto.listening.upload.ValidationIssueDto;
import com.youpass.backend.exception.business.UploadValidationException;

import java.util.List;

public class ExamEditValidationException extends UploadValidationException {
    public ExamEditValidationException(List<ValidationIssueDto> issues) {
        super(issues);
    }
}
