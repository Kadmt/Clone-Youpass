package com.youpass.backend.controller;

import com.fasterxml.jackson.databind.JsonNode;
import com.youpass.backend.dto.response.QuestionDto;

import java.util.ArrayList;
import java.util.List;

final class ExamQuestionViews {
    private ExamQuestionViews() {}

    static List<QuestionDto> questions(JsonNode content) {
        List<QuestionDto> questions = new ArrayList<>();
        for (var group : content.path("questionGroups"))
            for (var q : group.path("questions"))
                questions.add(QuestionDto.builder().id(q.path("id").asLong())
                        .questionText(q.path("questionText").asText(null))
                        .questionType(q.path("questionType").asText(null))
                        .optionsJson(q.path("optionsJson").asText(null)).build());
        return questions;
    }
}
