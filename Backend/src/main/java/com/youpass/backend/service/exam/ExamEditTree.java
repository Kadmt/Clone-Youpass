package com.youpass.backend.service.exam;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.node.ObjectNode;
import com.youpass.backend.dto.listening.upload.ValidationIssueDto;
import com.youpass.backend.enums.SeverityLevel;
import org.springframework.stereotype.Component;

import java.util.*;

/** Checks source identities against their immediate parent in the current snapshot. */
@Component
public class ExamEditTree {
    private enum Kind { ROOT, ITEM, GROUP, QUESTION, ANSWER }

    public void prepare(String skill, ExamSnapshots.Scope scope, ObjectNode input, ObjectNode current) {
        String field = skill.equals("reading") ? "passages" : "tracks";
        if (input.has("mockTimeLimitSeconds") && (scope != ExamSnapshots.Scope.GROUP || !skill.equals("listening")))
            throw invalid("content.mockTimeLimitSeconds","Chỉ áp dụng cho đề nhóm Listening.");
        checkNode(skill, Kind.ROOT, input, current, "content", field);
        if (scope == ExamSnapshots.Scope.SINGLE) {
            var items = input.path(field);
            if (items.size() != 1 || !Objects.equals(items.get(0).get("id"), current.path(field).get(0).get("id")))
                throw invalid("content." + field, "SINGLE phải giữ đúng định danh đề lẻ.");
            if (!Objects.equals(input.get("examTitle"), items.get(0).get("title")))
                throw invalid("content.examTitle", "Tiêu đề SINGLE phải khớp tiêu đề đề lẻ.");
        }
    }

    private void checkNode(String skill, Kind kind, ObjectNode node, JsonNode source, String path, String items) {
        boolean reading = skill.equals("reading");
        Set<String> fields = switch (kind) {
            case ROOT -> Set.of("examTitle", items,"mockTimeLimitSeconds");
            case ITEM -> reading ? Set.of("id","orderIndex","title","content","questionGroups")
                    : Set.of("id","orderIndex","title","audioUrl","transcript","questionGroups");
            case GROUP -> Set.of("id","orderIndex","groupType","instruction","sharedContent","imageUrl","questions");
            case QUESTION -> Set.of("id","questionNumber","questionText","questionType","optionsJson","answer",
                    "alternativeAnswers","needsAdminReview","warningMessage");
            case ANSWER -> reading ? Set.of("id","answerKey","normalizedAnswer","explanation","quoteInPassage","paragraphReference","transcriptReference")
                    : Set.of("id","answerKey","normalizedAnswer","explanation","quoteInTranscript");
        };
        for (var entry : node.properties()) {
            String key = entry.getKey();
            var value = entry.getValue();
            if (!fields.contains(key)) throw invalid(path + "." + key, "Trường không thuộc hợp đồng chỉnh sửa.");
            if ((key.equals("groupType") || key.equals("questionType")) && value.isTextual()) {
                try {
                    if (reading) com.youpass.backend.enums.ReadingQuestionType.valueOf(value.textValue());
                    else com.youpass.backend.enums.ListeningQuestionType.valueOf(value.textValue());
                } catch (IllegalArgumentException unknown) {
                    throw invalid(path + "." + key, "Dạng câu hỏi không hợp lệ.");
                }
            }
            if (key.equals("mockTimeLimitSeconds") && value.isNull()) continue;
            if (key.equals("mockTimeLimitSeconds") || key.equals("orderIndex") || key.equals("questionNumber")) {
                if (!value.isIntegralNumber() || !value.canConvertToInt() || value.intValue() < 1)
                    throw invalid(path + "." + key, "Cần số nguyên dương.");
            } else if (!Set.of("id",items,"questionGroups","questions","answer","alternativeAnswers",
                    "needsAdminReview","warningMessage","normalizedAnswer").contains(key) && !value.isTextual() && !value.isNull())
                throw invalid(path + "." + key, "Cần giá trị văn bản.");
        }
        switch (kind) {
            case ROOT -> children(skill, node, source, path, items, Kind.ITEM, items);
            case ITEM -> children(skill, node, source, path, "questionGroups", Kind.GROUP, items);
            case GROUP -> children(skill, node, source, path, "questions", Kind.QUESTION, items);
            case QUESTION -> {
                var answer = node.get("answer");
                if (!(answer instanceof ObjectNode object)) throw invalid(path + ".answer", "Thiếu đáp án.");
                var old = source == null ? null : source.get("answer");
                verifyId(object, old, path + ".answer");
                checkNode(skill, Kind.ANSWER, object, old, path + ".answer", items);
                if (node.has("alternativeAnswers")) {
                    if (!reading) throw invalid(path + ".alternativeAnswers", "Trường chỉ dành cho Reading.");
                    children(skill, node, source, path, "alternativeAnswers", Kind.ANSWER, items);
                } else if (source != null && source.path("alternativeAnswers").size() > 0)
                    throw invalid(path + ".alternativeAnswers", "Cần gửi đầy đủ danh sách đáp án thay thế.");
            }
            case ANSWER -> {
                if (node.path("answerKey").asText("").isBlank()) throw invalid(path + ".answerKey","Thiếu đáp án.");
            }
        }
    }

    private void children(String skill, ObjectNode node, JsonNode source, String path, String key, Kind kind, String items) {
        JsonNode children = node.path(key);
        if (!children.isArray()) throw invalid(path + "." + key, "Cần gửi đầy đủ danh sách.");
        Map<Long,JsonNode> originals = new HashMap<>();
        if (source != null)
            for (var child : source.path(key))
                if (child.path("id").isIntegralNumber()) originals.put(child.path("id").longValue(), child);
        for (int i = 0; i < children.size(); i++) {
            String childPath = path + "." + key + "[" + i + "]";
            if (!(children.get(i) instanceof ObjectNode child)) throw invalid(childPath,"Node phải là object.");
            JsonNode old = originals.remove(child.path("id").asLong(0));
            verifyId(child,old,childPath);
            checkNode(skill,kind,child,old,childPath,items);
        }
    }

    private void verifyId(ObjectNode node, JsonNode source, String path) {
        var id = node.get("id");
        if (id == null || id.isNull()) return;
        if (!id.isIntegralNumber() || !id.canConvertToLong() || source == null || id.longValue() != source.path("id").asLong(-1))
            throw invalid(path + ".id","ID không thuộc node cha hiện tại hoặc đã lặp.");
    }

    // Omitted optional fields and explicit null are equivalent. Preview flags are derived.
    JsonNode comparable(JsonNode source) {
        JsonNode copy = source.deepCopy();
        stripDerived(copy);
        return copy;
    }

    private void stripDerived(JsonNode node) {
        if (node instanceof ObjectNode obj) {
            obj.remove(List.of("needsAdminReview","warningMessage","normalizedAnswer"));
            if (obj.path("alternativeAnswers").isArray() && obj.path("alternativeAnswers").isEmpty())
                obj.remove("alternativeAnswers");
            obj.properties().removeIf(e -> e.getValue().isNull());
        }
        node.forEach(this::stripDerived);
    }

    static ExamEditValidationException invalid(String path, String message) {
        return new ExamEditValidationException(List.of(new ValidationIssueDto("EXAM_VALIDATION_FAILED", SeverityLevel.ERROR, path, message)));
    }
}
