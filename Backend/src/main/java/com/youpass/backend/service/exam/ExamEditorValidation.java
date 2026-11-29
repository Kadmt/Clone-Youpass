package com.youpass.backend.service.exam;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ObjectNode;
import com.youpass.backend.dto.listening.upload.ListeningUploadPreviewDto;
import com.youpass.backend.dto.listening.upload.ValidationIssueDto;
import com.youpass.backend.dto.reading.upload.ReadingUploadPreviewDto;
import com.youpass.backend.enums.SeverityLevel;
import com.youpass.backend.service.listening.ListeningValidationService;
import com.youpass.backend.service.reading.ReadingValidationService;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;

import java.util.List;

import static com.youpass.backend.service.validation.UploadValidationSupport.*;

@Service
@RequiredArgsConstructor
public class ExamEditorValidation {
    private final ObjectMapper json;
    private final ReadingValidationService reading;
    private final ListeningValidationService listening;

    public List<ValidationIssueDto> validate(String skill, boolean full, ObjectNode content) {
        boolean isReading = skill.equals("reading");
        String field = isReading ? "passages" : "tracks";
        var issues = isReading
                ? reading.validateAndEnrich(json.convertValue(content, ReadingUploadPreviewDto.class)).getIssues()
                : listening.validateAndEnrich(json.convertValue(content, ListeningUploadPreviewDto.class)).getIssues();
        for (var issue : issues) issue.setFieldPath("content." + issue.getFieldPath());

        required(content.path("examTitle").asText(null), "TITLE_MISSING", "content.examTitle", issues);
        var items = content.path(field);
        if (full && items.size() != (isReading ? 3 : 4)) {
            issue(issues, "FULL_PART_COUNT", "content." + field, "Số phần chưa đủ chuẩn IELTS.");
        }
        int expectedNumber = 1;
        for (int i = 0; i < items.size(); i++) {
            JsonNode item = items.get(i);
            String path = "content." + field + "[" + i + "]";
            required(item.path("title").asText(null), "TITLE_MISSING", path + ".title", issues);
            if (!isReading) required(item.path("audioUrl").asText(null), "AUDIO_MISSING", path + ".audioUrl", issues);
            if (!item.path("orderIndex").isIntegralNumber())
                issue(issues, "ORDER_MISSING", path + ".orderIndex", "Thiếu thứ tự phần.");
            var groups = item.path("questionGroups");
            for (int g = 0; g < groups.size(); g++) {
                String groupPath = path + ".questionGroups[" + g + "]";
                var group = groups.get(g);
                if (!group.path("orderIndex").isIntegralNumber())
                    issue(issues, "ORDER_MISSING", groupPath + ".orderIndex", "Thiếu thứ tự nhóm.");
                var questions = group.path("questions");
                for (int q = 0; q < questions.size(); q++) {
                    String questionPath = groupPath + ".questions[" + q + "]";
                    JsonNode question = questions.get(q);
                    JsonNode answer = question.path("answer");
                    if (answer.has("id") && answer.get("id").isNull()) {
                        for (String fieldName : List.of("explanation", isReading ? "quoteInPassage" : "quoteInTranscript")) {
                            if (blank(answer.path(fieldName).asText(null))) {
                                issues.add(new ValidationIssueDto("LEGACY_FIELD_MISSING", SeverityLevel.WARNING,
                                        questionPath + ".answer." + fieldName, "Dữ liệu cũ chưa lưu trường này."));
                            }
                        }
                    }
                    if (full && question.path("questionNumber").asInt(0) != expectedNumber)
                        issue(issues, "FULL_NUMBER_SEQUENCE", questionPath + ".questionNumber",
                                "Cần câu số " + expectedNumber + " tại vị trí này.");
                    expectedNumber++;
                }
            }
        }
        if (full && expectedNumber != 41)
            issue(issues, "FULL_QUESTION_COUNT", "content." + field, "Full exam phải có đúng 40 câu.");
        return issues;
    }
}
