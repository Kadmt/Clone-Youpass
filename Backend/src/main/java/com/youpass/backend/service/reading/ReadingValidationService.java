package com.youpass.backend.service.reading;

import com.youpass.backend.dto.reading.upload.*;
import com.youpass.backend.dto.listening.upload.ValidationIssueDto;
import com.youpass.backend.enums.ReadingQuestionType;
import com.youpass.backend.enums.SeverityLevel;
import org.springframework.stereotype.Service;

import java.util.*;
import static com.youpass.backend.service.validation.UploadValidationSupport.*;

@Service
public class ReadingValidationService {

    public ReadingUploadPreviewDto validateAndEnrich(ReadingUploadPreviewDto preview) {
        if (preview == null) {
            preview = new ReadingUploadPreviewDto();
        }
        List<ValidationIssueDto> issues = new ArrayList<>();
        preview.setIssues(issues);
        int total = 0;
        int errors = 0;
        int warnings = 0;

        Set<Integer> questionNumbers = new HashSet<>();
        Set<Integer> itemOrders = new HashSet<>();
        var items = preview.getPassages();

        if (collection(items, "passages", issues)) {
            for (int i = 0; i < items.size(); i++) {
                var item = items.get(i);
                String itemPath = "passages[" + i + "]";
                if (!element(item, itemPath, issues)) continue;

                int itemStart = issues.size();
                if (item.getOrderIndex() == null) item.setOrderIndex(i + 1);
                number(item.getOrderIndex(), itemOrders, itemPath + ".orderIndex", issues);
                required(item.getContent(), "PASSAGE_CONTENT_MISSING", itemPath + ".content", issues);
                boolean itemError = hasErrors(issues.subList(itemStart, issues.size()));
                Set<Integer> groupOrders = new HashSet<>();
                if (!collection(item.getQuestionGroups(), itemPath + ".questionGroups", issues)) continue;

                for (int g = 0; g < item.getQuestionGroups().size(); g++) {
                    var group = item.getQuestionGroups().get(g);
                    String groupPath = itemPath + ".questionGroups[" + g + "]";
                    if (!element(group, groupPath, issues)) continue;

                    int groupStart = issues.size();
                    if (group.getOrderIndex() == null) group.setOrderIndex(g + 1);
                    number(group.getOrderIndex(), groupOrders, groupPath + ".orderIndex", issues);
                    if (group.getGroupType() == null || group.getGroupType() == ReadingQuestionType.UNKNOWN) {
                        issue(issues, "GROUP_TYPE_UNKNOWN", groupPath + ".groupType",
                                "Chưa xác định dạng nhóm câu hỏi.");
                    }
                    if (requiresImage(group.getGroupType()) && blank(group.getImageUrl())) {
                        issue(issues, "IMAGE_MISSING", groupPath + ".imageUrl", "Thiếu ảnh cho dạng bài này.");
                    }
                    boolean groupError = hasErrors(issues.subList(groupStart, issues.size()));
                    if (!collection(group.getQuestions(), groupPath + ".questions", issues)) continue;

                    for (int q = 0; q < group.getQuestions().size(); q++) {
                        var question = group.getQuestions().get(q);
                        String questionPath = groupPath + ".questions[" + q + "]";
                        if (!element(question, questionPath, issues)) continue;

                        total++;
                        int questionStart = issues.size();
                        validateQuestion(question, group, questionPath, questionNumbers, issues);
                        var questionIssues = issues.subList(questionStart, issues.size());
                        boolean error = itemError || groupError || hasErrors(questionIssues);
                        boolean warning = questionIssues.stream()
                                .anyMatch(v -> v.getSeverity() == SeverityLevel.WARNING);
                        if (error) errors++;
                        if (warning) warnings++;
                        question.setNeedsAdminReview(error || warning);
                        // Legacy per-question message includes applicable parent errors.
                        List<String> messages = new ArrayList<>();
                        for (var issue : issues) {
                            String field = issue.getFieldPath();
                            if (field.startsWith(questionPath + ".")
                                    || field.equals(groupPath + ".imageUrl")
                                    || field.equals(groupPath + ".groupType")
                                    || field.equals(groupPath + ".orderIndex")
                                    || field.equals(itemPath + ".content")
                                    || field.equals(itemPath + ".orderIndex")) {
                                messages.add(issue.getMessage());
                            }
                        }
                        question.setWarningMessage(messages.isEmpty() ? null : String.join(" | ", messages));
                    }
                }
            }
        }
        preview.setTotalQuestions(total);
        preview.setErrorCount(errors);
        preview.setValidCount(total - errors);
        preview.setWarningCount(warnings);

        return preview;
    }

    private void validateQuestion(QuestionPreviewDto question, QuestionGroupPreviewDto group,
                                  String path, Set<Integer> numbers, List<ValidationIssueDto> issues) {
        number(question.getQuestionNumber(), numbers, path + ".questionNumber", issues);
        var type = question.getQuestionType();
        if (type == null || type == ReadingQuestionType.UNKNOWN) {
            issue(issues, "QUESTION_TYPE_UNKNOWN", path + ".questionType",
                    "AI chưa nhận diện được dạng bài cho câu hỏi này.");
        } else if (group.getGroupType() != null && group.getGroupType() != ReadingQuestionType.UNKNOWN
                && type != group.getGroupType()) {
            issue(issues, "QUESTION_TYPE_MISMATCH", path + ".questionType", "Dạng câu hỏi không khớp nhóm.");
        }

        var answer = question.getAnswer();
        if (answer == null || blank(answer.getAnswerKey())) {
            if (answer != null) answer.setNormalizedAnswer(null);
            issue(issues, "ANSWER_MISSING", path + ".answer.answerKey", "Thiếu đáp án đúng. Vui lòng điền đáp án.");
        } else {
            String key = answer.getAnswerKey().trim();
            answer.setNormalizedAnswer(type == ReadingQuestionType.MULTIPLE_CHOICE || type == ReadingQuestionType.IDENTIFYING_INFORMATION
                    ? key.toUpperCase(Locale.ROOT) : key.toLowerCase(Locale.ROOT));
            if (type == ReadingQuestionType.IDENTIFYING_INFORMATION) {
                String normalized = key.replaceAll("\\s+", " ").toUpperCase(Locale.ROOT);
                answer.setNormalizedAnswer(normalized);
                if (!Set.of("TRUE", "FALSE", "NOT GIVEN", "YES", "NO").contains(normalized)) {
                    issue(issues, "ANSWER_INVALID", path + ".answer.answerKey",
                            "Đáp án phải là TRUE/FALSE/NOT GIVEN hoặc YES/NO/NOT GIVEN.");
                }
            }
        }
        if (type == ReadingQuestionType.MULTIPLE_CHOICE) {
            options(question.getOptionsJson(), answer == null ? null : answer.getAnswerKey(), true, path, issues);
        }
        required(question.getQuestionText(), "QUESTION_TEXT_MISSING", path + ".questionText", issues);
    }

    private boolean requiresImage(ReadingQuestionType type) {
        return type == ReadingQuestionType.DIAGRAM_LABEL_COMPLETION;
    }
}
