package com.youpass.backend.service.reading;

import com.youpass.backend.dto.reading.upload.ReadingUploadPreviewDto;
import com.youpass.backend.dto.response.reading.ParsedQuestionGroup;
import lombok.extern.slf4j.Slf4j;
import org.springframework.ai.chat.client.ChatClient;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.stereotype.Service;

import java.io.File;
import java.io.IOException;

@Service
@Slf4j
public class ReadingAiParserService {

    private final ChatClient chatClient;

    public ReadingAiParserService(@Qualifier("googleAiChatModel") ChatClient chatClient){
        this.chatClient = chatClient;
    }

    public ReadingUploadPreviewDto parseDocument(String extractedText) {
            String SystemPrompt =
                    """
                       Bạn là chuyên gia phân tích và chuẩn hóa đề thi IELTS Reading cao cấp.
                       Nhiệm vụ của bạn là nhận diện chính xác nhóm câu hỏi được cung cấp trong {extractedText} và đưa về đúng 1 trong 9 dạng bài IELTS Reading chuẩn sau:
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
                       - Cấu trúc tài liệu: Phân chia tài liệu thành danh sách các bài đọc (passages). Mỗi bài đọc gồm:
                              + orderIndex (1, 2, 3), title (tiêu đề bài đọc), content (toàn văn nội dung bài đọc).
                              + questionGroups: Danh sách các nhóm câu hỏi thuộc bài đọc tương ứng.
                       - Mỗi nhóm câu hỏi (questionGroup):
                              + groupType: 1 trong 10 enum chuẩn IELTS.
                              + instruction: Chỉ dẫn làm bài.
                              + sharedContent: Đoạn tóm tắt đục lỗ, danh sách heading hoặc pool lựa chọn (nếu có).
                              + questions: Danh sách câu hỏi kèm đáp án đúng (answerKey), trích dẫn (quoteInPassage) và giải thích (explanation).
                       """;
            var promptSpec = chatClient.prompt().system(system -> system
                    .text(SystemPrompt)
                    .param("extractedText", extractedText));

        return callWithRetry(promptSpec);
        }


    private ReadingUploadPreviewDto callWithRetry(ChatClient.ChatClientRequestSpec promptspec) {
        int MaxAttempts = 3;
        long backOffDelays = 2000;

        for (int attemp = 1; attemp <= MaxAttempts; attemp ++) {
            try {
                return promptspec.call().entity(ReadingUploadPreviewDto.class, spec -> spec.validateSchema());
            } catch (Exception e) {
                log.warn("Gọi gemini thất bại lần: {}/{}: {}", attemp, MaxAttempts, e.getMessage());
                if (attemp == MaxAttempts) {
                    throw e;
                }
                try {
                    Thread.sleep(backOffDelays);
                    backOffDelays *= 2;
                } catch (InterruptedException ie) {
                    Thread.currentThread().interrupt();
                    throw new RuntimeException("Tiến trình bị ngắt khi retry", ie);
                }
            }
        }
        throw new RuntimeException("UNKNOWN");
    }

}









