package com.youpass.backend.service.reading;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.youpass.backend.dto.reading.upload.*;
import com.youpass.backend.enums.ReadingQuestionType;
import com.youpass.backend.service.ai.provider.LlmProvider;
import lombok.Data;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.stereotype.Service;

import java.util.*;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

@Service
@Slf4j
// Đang xử lí thủ công thay vì dùng Spring AI
public class ReadingAiParserService {

    private final LlmProvider llmProvider;
    private final ObjectMapper objectMapper;

    public ReadingAiParserService(@Qualifier("GeminiProvider") LlmProvider llmProvider) {
        this.llmProvider = llmProvider;
        this.objectMapper = new ObjectMapper();
    }



    public interface ProgressCallback {
        void onProgress(int progress, String stepDescription);
    }

    /**
     * Phân tích văn bản đề thi thô thành đối tượng ReadingUploadPreviewDto
     * bằng mô hình AI Google Gemini qua cơ chế Structured Output phân tầng
     */
    public ReadingUploadPreviewDto parseDocument(
            String rawText,
            String testTitle,
            Long targetTestGroupId,
            ProgressCallback callback
    ) {
        log.info("Bắt đầu AI Parsing cho tài liệu với AI Provider: {}", llmProvider.getProviderName());
        if (callback != null) {
            callback.onProgress(25, "Đang phân tích cấu trúc tài liệu và các bài đọc...");
        }

        // 1. Tách Answer Key ở cuối bài (nếu có)
        ExtractedDocumentStructure docStructure = splitDocumentStructure(rawText);
        String effectiveTitle = (testTitle != null && !testTitle.isBlank()) 
                ? testTitle 
                : docStructure.detectedTitle;

        boolean isSinglePart = docStructure.rawPassages.size() <= 1;

        List<PassagePreviewDto> passages = new ArrayList<>();
        int totalPassages = docStructure.rawPassages.size();

        for (int pIdx = 0; pIdx < totalPassages; pIdx++) {
            RawPassageBlock rawPassage = docStructure.rawPassages.get(pIdx);
            int passageNumber = pIdx + 1;

            if (callback != null) {
                int baseProgress = 30 + (int) (((double) pIdx / totalPassages) * 50);
                callback.onProgress(baseProgress, String.format("Đang phân tích bài đọc %d/%d bằng AI (%s)...", 
                        passageNumber, totalPassages, llmProvider.getProviderName()));
            }

            PassagePreviewDto passageDto = parseSinglePassage(rawPassage, passageNumber, docStructure.answerKeySection, callback, pIdx, totalPassages);
            passages.add(passageDto);
        }

        return ReadingUploadPreviewDto.builder()
                .testTitle(effectiveTitle)
                .isSinglePart(isSinglePart)
                .targetTestGroupId(targetTestGroupId)
                .passages(passages)
                .build();
    }

    private PassagePreviewDto parseSinglePassage(
            RawPassageBlock rawPassage,
            int passageOrderIndex,
            String answerKeySection,
            ProgressCallback callback,
            int currentPassageIndex,
            int totalPassages
    ) {
        // Tách các Question Groups trong passage này
        List<String> groupBlocks = splitQuestionGroups(rawPassage.questionsText);
        List<QuestionGroupPreviewDto> groupDtos = new ArrayList<>();

        int groupCount = groupBlocks.size();
        for (int gIdx = 0; gIdx < groupCount; gIdx++) {
            String groupRawText = groupBlocks.get(gIdx);
            int groupOrderIndex = gIdx + 1;

            if (callback != null) {
                int progress = 30 + (int) ((((double) currentPassageIndex + ((double) gIdx / groupCount)) / totalPassages) * 50);
                callback.onProgress(progress, String.format("Passage %d: Đang phân tích nhóm câu hỏi %d/%d...", 
                        passageOrderIndex, groupOrderIndex, groupCount));
            }

            QuestionGroupPreviewDto groupDto = parseQuestionGroupWithAi(
                    rawPassage.passageContent,
                    groupRawText,
                    answerKeySection,
                    groupOrderIndex
            );
            groupDtos.add(groupDto);
        }

        return PassagePreviewDto.builder()
                .orderIndex(passageOrderIndex)
                .title(rawPassage.title)
                .content(rawPassage.passageContent)
                .questionGroups(groupDtos)
                .build();
    }

    private QuestionGroupPreviewDto parseQuestionGroupWithAi(
            String passageContent,
            String groupRawText,
            String answerKeySection,
            int groupOrderIndex
    ) {
        String systemPrompt = buildSystemPrompt();
        String userPrompt = buildUserPrompt(passageContent, groupRawText, answerKeySection);
        Map<String, Object> schema = buildQuestionGroupSchema();

        try {
            ParsedQuestionGroup parsed = llmProvider.generateStructuredOutput(
                    systemPrompt,
                    userPrompt,
                    "parse_reading_question_group",
                    schema,
                    ParsedQuestionGroup.class
            );

            ReadingQuestionType qType = ReadingQuestionType.fromString(parsed.getGroupType());

            List<QuestionPreviewDto> questions = new ArrayList<>();
            if (parsed.getQuestions() != null) {
                for (ParsedQuestion pq : parsed.getQuestions()) {
                    AnswerPreviewDto answerDto = AnswerPreviewDto.builder()
                            .answerKey(pq.getAnswerKey())
                            .explanation(pq.getExplanation())
                            .quoteInPassage(pq.getQuoteInPassage())
                            .paragraphReference(pq.getParagraphReference())
                            .build();

                    QuestionPreviewDto qDto = QuestionPreviewDto.builder()
                            .questionNumber(pq.getQuestionNumber())
                            .questionText(pq.getQuestionText())
                            .questionType(qType)
                            .optionsJson(pq.getOptionsJson())
                            .answer(answerDto)
                            .needsAdminReview(false)
                            .build();

                    questions.add(qDto);
                }
            }

            return QuestionGroupPreviewDto.builder()
                    .orderIndex(groupOrderIndex)
                    .groupType(qType)
                    .instruction(parsed.getInstruction())
                    .sharedContent(parsed.getSharedContent())
                    .questions(questions)
                    .build();

        } catch (Exception e) {
            log.error("AI trích xuất thất bại cho nhóm câu hỏi {}, fallback sang UNKNOWN: {}", groupOrderIndex, e.getMessage());
            // Fallback khi AI gặp lỗi với group này: tạo group UNKNOWN để Admin tự điền
            QuestionPreviewDto fallbackQuestion = QuestionPreviewDto.builder()
                    .questionNumber(groupOrderIndex)
                    .questionText(groupRawText)
                    .questionType(ReadingQuestionType.UNKNOWN)
                    .needsAdminReview(true)
                    .warningMessage("⚠️ AI gặp lỗi khi phân tích nhóm câu hỏi này: " + e.getMessage())
                    .build();

            return QuestionGroupPreviewDto.builder()
                    .orderIndex(groupOrderIndex)
                    .groupType(ReadingQuestionType.UNKNOWN)
                    .instruction("Chưa phân loại được")
                    .questions(List.of(fallbackQuestion))
                    .build();
        }
    }

    private String buildSystemPrompt() {
        return """
                Bạn là chuyên gia phân tích và chuẩn hóa đề thi IELTS Reading cao cấp.
                Nhiệm vụ của bạn là nhận diện chính xác nhóm câu hỏi được cung cấp và đưa về đúng 1 trong 9 dạng bài IELTS Reading chuẩn sau:
                1. DIAGRAM_LABEL_COMPLETION: Hoàn thành nhãn dán biểu đồ / sơ đồ quy trình
                2. IDENTIFYING_INFORMATION: Câu hỏi xác định thông tin (True/False/Not Given hoặc Yes/No/Not Given)
                3. MATCHING_FEATURES: Nối nội dung / đối tượng (nhà khoa học, năm, địa danh) với đặc điểm
                4. MATCHING_HEADINGS: Nối tiêu đề (heading i-x) cho các đoạn văn A, B, C...
                5. MATCHING_INFORMATION: Nối thông tin (đoạn văn nào chứa thông tin X?)
                6. MATCHING_SENTENCE_ENDINGS: Kết hợp các vế câu (nối nửa đầu câu với danh sách nửa đuôi câu A-G)
                7. MULTIPLE_CHOICE: Câu hỏi trắc nghiệm chọn 1 hoặc nhiều đáp án (A, B, C, D)
                8. SENTENCE_COMPLETION: Hoàn thành câu (bao gồm Summary Completion, Table Completion, Note Completion có chỗ đục lỗ)
                9. SHORT_ANSWER: Dạng câu hỏi với câu trả lời ngắn (giới hạn từ)
                10. UNKNOWN: Nếu không thể nhận diện được dạng bài
                
                Yêu cầu bắt buộc:
                - Xác định rõ groupType (1 trong 10 enum nêu trên).
                - Trích xuất instruction (chỉ dẫn chung, ví dụ: 'Do the following statements agree with...', 'Choose NO MORE THAN TWO WORDS...').
                - Nếu có nội dung dùng chung (List of Headings, Features pool, đoạn tóm tắt đục lỗ [1], [2], Word pool), hãy lưu vào sharedContent.
                - Trích xuất danh sách câu hỏi: số thứ tự (questionNumber), nội dung câu (questionText), danh sách lựa chọn optionsJson (nếu là trắc nghiệm hoặc có danh sách lựa chọn), đáp án đúng (answerKey), lời giải thích (explanation), và trích dẫn câu trong bài đọc chứng minh cho đáp án (quoteInPassage).
                """;
    }

    private String buildUserPrompt(String passageContent, String groupRawText, String answerKeySection) {
        StringBuilder sb = new StringBuilder();
        sb.append("=== NỘI DUNG BÀI ĐỌC (PASSAGE) ===\n").append(passageContent).append("\n\n");
        sb.append("=== NHÓM CÂU HỎI CẦN TRÍCH XUẤT ===\n").append(groupRawText).append("\n\n");
        if (answerKeySection != null && !answerKeySection.isBlank()) {
            sb.append("=== PHẦN ĐÁP ÁN (ANSWER KEY TÌM THẤY TRONG FILE) ===\n").append(answerKeySection).append("\n\n");
        }
        sb.append("Hãy phân tích và trích xuất dữ liệu có cấu trúc cho nhóm câu hỏi trên.");
        return sb.toString();
    }

    private Map<String, Object> buildQuestionGroupSchema() {
        Map<String, Object> questionItem = new HashMap<>();
        questionItem.put("type", "object");
        questionItem.put("properties", Map.of(
                "questionNumber", Map.of("type", "integer", "description", "Số thứ tự câu hỏi (ví dụ: 1, 2, 14, 27...)"),
                "questionText", Map.of("type", "string", "description", "Nội dung câu hỏi hoặc câu có chỗ trống"),
                "optionsJson", Map.of("type", "string", "description", "JSON danh sách các lựa chọn (ví dụ: '{\"A\": \"...\", \"B\": \"...\"}') hoặc null"),
                "answerKey", Map.of("type", "string", "description", "Đáp án đúng (ví dụ: 'TRUE', 'A', 'greenhouse effect')"),
                "explanation", Map.of("type", "string", "description", "Lời giải thích ngắn gọn bằng tiếng Việt vì sao đáp án đúng"),
                "quoteInPassage", Map.of("type", "string", "description", "Đoạn văn trích dẫn trực tiếp từ bài đọc chứng minh cho đáp án"),
                "paragraphReference", Map.of("type", "string", "description", "Vị trí trong bài (ví dụ: 'Paragraph 2', 'Section B')")
        ));
        questionItem.put("required", List.of("questionNumber", "questionText", "answerKey"));

        Map<String, Object> schema = new HashMap<>();
        schema.put("type", "object");
        schema.put("properties", Map.of(
                "groupType", Map.of("type", "string", "description", "1 trong 9 dạng bài IELTS Reading: DIAGRAM_LABEL_COMPLETION, IDENTIFYING_INFORMATION, MATCHING_FEATURES, MATCHING_HEADINGS, MATCHING_INFORMATION, MATCHING_SENTENCE_ENDINGS, MULTIPLE_CHOICE, SENTENCE_COMPLETION, SHORT_ANSWER, hoặc UNKNOWN"),
                "instruction", Map.of("type", "string", "description", "Chỉ dẫn chung của nhóm câu hỏi"),
                "sharedContent", Map.of("type", "string", "description", "Nội dung dùng chung (List of Headings, Features pool, đoạn tóm tắt đục lỗ...) hoặc null"),
                "questions", Map.of("type", "array", "description", "Danh sách các câu hỏi trong nhóm này", "items", questionItem)
        ));
        schema.put("required", List.of("groupType", "instruction", "questions"));
        return schema;
    }

    // Helper tách cấu trúc tài liệu cơ bản
    private ExtractedDocumentStructure splitDocumentStructure(String rawText) {
        String answerKey = "";
        String body = rawText;

        // Dò phần Answer Key ở cuối tài liệu (Answers, Answer Key, Đáp án)
        Pattern ansPattern = Pattern.compile("(?i)\\n\\s*(answer\\s*key|answers|đáp\\s*án)\\s*[:\\n]", Pattern.MULTILINE);
        Matcher ansMatcher = ansPattern.matcher(rawText);
        if (ansMatcher.find()) {
            body = rawText.substring(0, ansMatcher.start()).trim();
            answerKey = rawText.substring(ansMatcher.end()).trim();
        }

        // Dò tiêu đề chung của bài thi
        String detectedTitle = "IELTS Reading Test";
        String[] lines = body.split("\n");
        for (String line : lines) {
            String trimmed = line.trim();
            if (!trimmed.isBlank() && trimmed.length() > 5 && trimmed.length() < 120 &&
                    !trimmed.toUpperCase().startsWith("READING PASSAGE") &&
                    !trimmed.toUpperCase().startsWith("QUESTIONS")) {
                detectedTitle = trimmed;
                break;
            }
        }

        // Tách các Passages (READING PASSAGE 1, 2, 3 hoặc PART 1, 2, 3)
        List<RawPassageBlock> rawPassages = new ArrayList<>();
        Pattern passagePattern = Pattern.compile("(?i)\\n?\\s*(reading\\s+passage\\s+\\d+|passage\\s+\\d+|part\\s+\\d+)", Pattern.MULTILINE);
        Matcher pMatcher = passagePattern.matcher(body);

        List<Integer> splitIndices = new ArrayList<>();
        List<String> headers = new ArrayList<>();
        while (pMatcher.find()) {
            splitIndices.add(pMatcher.start());
            headers.add(pMatcher.group(1));
        }

        if (splitIndices.isEmpty()) {
            // Chỉ có 1 passage đơn lẻ
            rawPassages.add(parseRawPassageText(body, detectedTitle));
        } else {
            for (int i = 0; i < splitIndices.size(); i++) {
                int start = splitIndices.get(i);
                int end = (i + 1 < splitIndices.size()) ? splitIndices.get(i + 1) : body.length();
                String passageText = body.substring(start, end).trim();
                String header = headers.get(i);
                rawPassages.add(parseRawPassageText(passageText, header));
            }
        }

        return new ExtractedDocumentStructure(detectedTitle, rawPassages, answerKey);
    }

    private RawPassageBlock parseRawPassageText(String text, String defaultTitle) {
        // Tách giữa Reading Text và Questions
        Pattern qSplit = Pattern.compile("(?i)\\n\\s*(questions?\\s+\\d+)", Pattern.MULTILINE);
        Matcher qMatcher = qSplit.matcher(text);

        String passageContent;
        String questionsText;
        String passageTitle = defaultTitle;

        if (qMatcher.find()) {
            passageContent = text.substring(0, qMatcher.start()).trim();
            questionsText = text.substring(qMatcher.start()).trim();
        } else {
            passageContent = text;
            questionsText = "";
        }

        // Tìm tiêu đề cụ thể của bài đọc (dòng đầu tiên có ý nghĩa sau header "Reading Passage X")
        String[] pLines = passageContent.split("\n");
        for (String pLine : pLines) {
            String clean = pLine.trim();
            if (!clean.isBlank() && !clean.toUpperCase().startsWith("READING PASSAGE") && clean.length() < 100) {
                passageTitle = clean;
                break;
            }
        }

        return new RawPassageBlock(passageTitle, passageContent, questionsText);
    }

    private List<String> splitQuestionGroups(String questionsText) {
        if (questionsText == null || questionsText.isBlank()) {
            return List.of();
        }

        List<String> groups = new ArrayList<>();
        Pattern groupHeaderPattern = Pattern.compile("(?i)(questions?\\s+\\d+\\s*(?:-|to|–|—)\\s*\\d+)", Pattern.MULTILINE);
        Matcher matcher = groupHeaderPattern.matcher(questionsText);

        List<Integer> startPositions = new ArrayList<>();
        while (matcher.find()) {
            startPositions.add(matcher.start());
        }

        if (startPositions.isEmpty()) {
            groups.add(questionsText);
        } else {
            for (int i = 0; i < startPositions.size(); i++) {
                int start = startPositions.get(i);
                int end = (i + 1 < startPositions.size()) ? startPositions.get(i + 1) : questionsText.length();
                groups.add(questionsText.substring(start, end).trim());
            }
        }

        return groups;
    }

    private record ExtractedDocumentStructure(String detectedTitle, List<RawPassageBlock> rawPassages, String answerKeySection) {}
    private record RawPassageBlock(String title, String passageContent, String questionsText) {}

    @Data
    public static class ParsedQuestionGroup {
        private String groupType;
        private String instruction;
        private String sharedContent;
        private List<ParsedQuestion> questions;
    }

    @Data
    public static class ParsedQuestion {
        private Integer questionNumber;
        private String questionText;
        private String optionsJson;
        private String answerKey;
        private String explanation;
        private String quoteInPassage;
        private String paragraphReference;
    }
}
