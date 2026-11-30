package com.youpass.backend.service.exam;

import lombok.Getter;

@Getter
public class ExamAttemptException extends RuntimeException {
    private final String code;

    public ExamAttemptException(String code, String message) {
        super(message);
        this.code = code;
    }
}
