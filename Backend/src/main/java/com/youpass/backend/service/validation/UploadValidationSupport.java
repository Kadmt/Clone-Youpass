package com.youpass.backend.service.validation;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.youpass.backend.dto.listening.upload.ValidationIssueDto;
import com.youpass.backend.enums.SeverityLevel;
import java.util.*;

/** Shared, deterministic rules; no database access or AI calls. */
public final class UploadValidationSupport {
    private static final ObjectMapper JSON = new ObjectMapper()
            .enable(com.fasterxml.jackson.core.JsonParser.Feature.STRICT_DUPLICATE_DETECTION)
            .enable(com.fasterxml.jackson.databind.DeserializationFeature.FAIL_ON_TRAILING_TOKENS);

    private UploadValidationSupport() {}
    public static String normalizeAnswerKey(String answerKey, String type) {
        String key = answerKey.trim();
        if ("IDENTIFYING_INFORMATION".equals(type)) return key.replaceAll("\\s+", " ").toUpperCase(Locale.ROOT);
        if ("MULTIPLE_CHOICE".equals(type)) return key.toUpperCase(Locale.ROOT);
        return key.toLowerCase(Locale.ROOT);
    }
    public static boolean blank(String value) { return value == null || value.isBlank(); }
    public static void issue(List<ValidationIssueDto> issues, String code, String path, String message) {
        issues.add(new ValidationIssueDto(code, SeverityLevel.ERROR, path, message));
    }
    public static boolean hasErrors(List<ValidationIssueDto> issues) {
        return issues.stream().anyMatch(i -> i.getSeverity() == SeverityLevel.ERROR);
    }
    public static void required(String value, String code, String path, List<ValidationIssueDto> issues) {
        if (blank(value)) issue(issues, code, path, "Trường này không được để trống.");
    }
    public static void number(Integer number, Set<Integer> seen, String path, List<ValidationIssueDto> issues) {
        if (number == null || number <= 0) issue(issues, "NUMBER_INVALID", path, "Số thứ tự phải lớn hơn 0.");
        else if (!seen.add(number)) issue(issues, "NUMBER_DUPLICATE", path, "Số thứ tự bị trùng.");
    }
    public static boolean collection(List<?> values, String path, List<ValidationIssueDto> issues) {
        if (values == null || values.isEmpty()) {
            issue(issues, "COLLECTION_EMPTY", path, "Danh sách không được để trống.");
            return false;
        }
        return true;
    }
    public static boolean element(Object value, String path, List<ValidationIssueDto> issues) {
        if (value != null) return true;
        issue(issues, "ELEMENT_NULL", path, "Phần tử không được null.");
        return false;
    }
    public static void options(String raw, String answer, boolean allowArray, String path,
                               List<ValidationIssueDto> issues) {
        if (blank(raw)) {
            issue(issues, "OPTIONS_MISSING", path + ".optionsJson", "Thiếu danh sách lựa chọn.");
            return;
        }
        Set<String> labels = new HashSet<>();
        try {
            JsonNode root = JSON.readTree(raw);
            if (root == null || (!root.isObject() && !(allowArray && root.isArray())) || root.isEmpty())
                throw new IllegalArgumentException();
            if (root.isObject()) {
                var fields = root.fields();
                while (fields.hasNext()) {
                    var field = fields.next();
                    String label = field.getKey().trim().toUpperCase(Locale.ROOT);
                    if (blank(label) || !field.getValue().isTextual() || blank(field.getValue().asText())
                            || !labels.add(label)) throw new IllegalArgumentException();
                }
            } else {
                if (root.size() > 26) throw new IllegalArgumentException();
                for (int i = 0; i < root.size(); i++) {
                    if (!root.get(i).isTextual() || blank(root.get(i).asText())) throw new IllegalArgumentException();
                    labels.add(String.valueOf((char) ('A' + i)));
                }
            }
        } catch (Exception e) {
            issue(issues, "OPTIONS_INVALID", path + ".optionsJson", "Lựa chọn phải là JSON hợp lệ, không rỗng.");
            return;
        }
        if (blank(answer)) return;
        String key = answer.trim().toUpperCase(Locale.ROOT);
        if (labels.contains(key)) return;
        if (key.matches("[A-Z0-9]+")) {
            issue(issues, "ANSWER_NOT_IN_OPTIONS", path + ".answer.answerKey", "Đáp án không thuộc danh sách lựa chọn.");
        } else {
            issues.add(new ValidationIssueDto("ANSWER_REVIEW_REQUIRED", SeverityLevel.WARNING,
                    path + ".answer.answerKey", "Cần kiểm tra đáp án nhiều lựa chọn hoặc biến thể."));
        }
    }
}

