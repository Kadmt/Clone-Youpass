package com.youpass.backend.exception.business;

import com.youpass.backend.dto.listening.upload.ValidationIssueDto;
import java.util.List;

public class UploadValidationException extends IllegalArgumentException {
    private final List<ValidationIssueDto> issues;
    public UploadValidationException(List<ValidationIssueDto> issues) {
        super("Dữ liệu đề thi chưa hợp lệ.");
        this.issues = List.copyOf(issues);
    }
    public List<ValidationIssueDto> getIssues() { return issues; }
}

