package com.youpass.backend.service.exam;

public class ExamEditConflict extends RuntimeException {
    public ExamEditConflict(String message) {
        super(message);
    }
}
