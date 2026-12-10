package com.youpass.backend.entity;

public interface GradableQuestion {
    Long getId();
    String getCorrectAnswer();
    default java.util.List<String> alternativeAnswerKeys() { return java.util.List.of(); }
    String getQuestionText();
    Enum<?> getQuestionType();
    String getOptionsJson();
}
