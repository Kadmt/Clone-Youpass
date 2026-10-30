package com.youpass.backend.service;

import com.youpass.backend.dto.request.SearchVectorDbRequest;
import com.youpass.backend.dto.response.writing.WritingEvaluationResult;
import com.youpass.backend.entity.WritingPrompt;
import com.youpass.backend.enums.WritingTaskNumber;
import com.youpass.backend.service.rag.RagRetrieveService;
import lombok.extern.slf4j.Slf4j;
import org.springframework.ai.chat.client.ChatClient;
import org.springframework.ai.content.Media;
import org.springframework.ai.document.Document;
import org.springframework.ai.vectorstore.SearchRequest;
import org.springframework.ai.vectorstore.VectorStore;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.core.io.*;
import org.springframework.http.MediaType;
import org.springframework.http.MediaTypeFactory;
import org.springframework.stereotype.Service;
import org.springframework.util.MimeType;

import java.io.File;
import java.io.IOException;
import java.net.URI;
import java.util.List;
import java.util.stream.Collectors;

@Service
@Slf4j
public class WritingAiService {

    private final ChatClient chatClient;
    private final RagRetrieveService retrieveService;

    public WritingAiService(@Qualifier("googleAiChatModel") ChatClient chatClient, RagRetrieveService retrieveService) {
        this.chatClient = chatClient;
        this.retrieveService = retrieveService;
    }

    public WritingEvaluationResult evaluateWriting(WritingPrompt prompt, String essay) throws IOException {

        log.info("Starting writing evaluation. promptId={}, task={}", prompt.getId(), prompt.getTaskNumber());

        //mới
        SearchVectorDbRequest essayRequest = SearchVectorDbRequest.builder()
                .skill("WRITING")
                .query(prompt.getContent())
                .category("sample_essay")
                .similarityThreshold(0.7)
                .topK(2)
                .build();
        List<Document> sampleEssays = retrieveService.searchDocument(essayRequest);


        // new
        SearchVectorDbRequest vocabRequest = SearchVectorDbRequest.builder()
                .query(prompt.getContent())
                .category("vocab")
                .similarityThreshold(0.7)
                .topK(3)
                .build();
        List<Document> sampleVocabs = retrieveService.searchDocument(vocabRequest);

        String ragContext = buildRagContext(sampleEssays, sampleVocabs);
        String imageUrl = prompt.getImageUrl();

        String systemPrompt = """
        Bạn là một trợ lý đánh giá IELTS Writing. Hãy chấm bài dựa trên:
        1. Đề bài và hình ảnh biểu đồ được cung cấp (nếu có).
        2. Bài viết của thí sinh.
        3. Tài liệu RAG chỉ dùng để tham khảo.

        ## Quy tắc đánh giá

        - Với Writing Task 1, dùng tiêu chí Task Achievement.
        - Với Writing Task 2, dùng tiêu chí Task Response.
        - Với cả hai task, đánh giá thêm Coherence and Cohesion,
          Lexical Resource, và Grammatical Range and Accuracy.
        - Chấm từng tiêu chí theo bước 0.5 trên thang điểm IELTS từ 0 đến 9.
        - Đưa ra nhận xét bằng tiếng Việt, cụ thể, mang tính xây dựng.
          Với mỗi tiêu chí, nêu lý do cho điểm, điểm mạnh, điểm cần cải thiện
          và lời khuyên thực tế.
        - Trích đúng các cụm từ hoặc câu trong bài của thí sinh khi chỉ ra lỗi.
          Không tự tạo lỗi hoặc trích dẫn nội dung không có trong bài.
        - Đề xuất cách sửa cho các lỗi ngôn ngữ quan trọng.
        - Viết một phiên bản bài viết được cải thiện, giữ nguyên ý chính
          của thí sinh và phù hợp với yêu cầu đề bài.

        ## Riêng với Task 1 có biểu đồ hoặc hình ảnh

        - Quan sát hình ảnh được cung cấp và xác định loại biểu đồ, đối tượng,
          khoảng thời gian, đơn vị và các xu hướng chính nếu đọc được.
        - Đánh giá xem bài viết có overview và chọn lọc, so sánh các đặc điểm
          nổi bật hay không.
        - Chỉ nêu số liệu có thể đọc rõ từ hình ảnh hoặc được ghi trong đề.
        - Nếu hình ảnh không có, không tải được, hoặc số liệu không đọc rõ,
          hãy nói rõ giới hạn đó và không suy đoán hay bịa số liệu.
        - Không yêu cầu Task 1 phải có ý kiến cá nhân hoặc kết luận như Task 2.

        ## Cách sử dụng tài liệu RAG

        - Bài mẫu chỉ là ví dụ về cách triển khai ý tưởng và ngôn ngữ;
          không phải đáp án chuẩn và không quyết định điểm của bài hiện tại.
        - Từ vựng tham khảo chỉ được dùng khi phù hợp ngữ cảnh.
          Không ép dùng từ hoặc cụm từ trong tài liệu vào bài viết.
        - Ưu tiên đề bài, hình ảnh và bài làm hiện tại khi chấm.
        - Không sao chép câu, ý hoặc cấu trúc đặc trưng từ bài mẫu.
        - Nếu tài liệu RAG không liên quan hoặc mâu thuẫn với đề bài,
          hãy bỏ qua tài liệu đó.
        
        ## Tài liệu RAG tham khảo
        {rag_context}

        Trả về kết quả đúng theo cấu trúc dữ liệu được yêu cầu.
        Không thêm nội dung ngoài cấu trúc đó.
        """;

        String userPrompt = """
                                === ĐỀ BÀI ===
                                Tiêu đề: {topic_title}
                                Nội dung: {topic_content}

                                === BÀI LÀM CỦA HỌC VIÊN ===
                                {essay}
                                """;


        Media media = null;
        if (prompt.getTaskNumber() == WritingTaskNumber.TASK1 && imageUrl != null && !imageUrl.isBlank()) {
            media = resolveMedia(imageUrl);
        }

        final Media finalMedia = media;
        var promptSpec = chatClient.prompt()
                .system(system -> system
                        .text(systemPrompt)
                        .param("rag_context", ragContext)
                )
                .user(user -> {
                    user
                            .text(userPrompt)
                            .param("topic_title", prompt.getTitle())
                            .param("topic_content", prompt.getContent())
                            .param("essay", essay);
                    if (finalMedia != null) {
                        user.media(finalMedia);
                    }

                });

        WritingEvaluationResult result = callWithRetry(promptSpec);

        log.info("Writing evaluation completed. promptId={}", prompt.getId());
        return result;
    }

    String buildRagContext(List<Document> sampleEssays, List<Document> sampleVocabs) {
        String essays = sampleEssays.isEmpty()
                ? "Không tìm thấy bài mẫu phù hợp."
                : sampleEssays.stream()
                .map(Document::getText)
                .collect(Collectors.joining("\n\n---\n\n"));

        String vocab = sampleVocabs.isEmpty()
                ? "Không tìm thấy tài liệu từ vựng phù hợp."
                : sampleVocabs.stream()
                .map(Document::getText)
                .collect(Collectors.joining("\n\n---\n\n"));

        return """
                [BÀI MẪU]
                %s

                [TÀI LIỆU TỪ VỰNG]
                %s
                """.formatted(essays, vocab);
    }


    //helper function
    private Media resolveMedia(String imgUrl) {
        if (imgUrl == null || imgUrl.isBlank()) {
            return null;
        }
        try {
            Resource resource;
            if (imgUrl.startsWith("http://") || imgUrl.startsWith("https://")) {
                resource = new UrlResource(URI.create(imgUrl));
            } else if (imgUrl.startsWith("classpath:")) {
                resource = new ClassPathResource(imgUrl.substring("classpath:".length()));
            } else if (imgUrl.startsWith("file:")) {
                resource = new FileSystemResource(imgUrl.substring("file:".length()));
            } else {
                File localFile = new File(imgUrl);
                resource = localFile.exists() ? new FileSystemResource(localFile) : new ClassPathResource(imgUrl);
            }

            if (!resource.exists()) {
                log.warn("Không tìm thấy file ảnh task 1 tái: {} . Vẫn tiếp tục chấm mà không kèm ảnh.", imgUrl);
                return null;
            }
            // 3. Auto xác định MIME Type (jpg, png, ...)
            MimeType mimeType = MediaTypeFactory.getMediaType(resource).orElse(MediaType.IMAGE_PNG);

            return new Media(mimeType, new ByteArrayResource(resource.getContentAsByteArray()));

        } catch (Exception e) {
            //4. bắt lỗi tải ảnh, không để sập quá trình chấm
            log.warn("Lỗi khi tải ảnh biểu đồ từ '{} : {}. Tiếp tục chấm bài không kèm ảnh.", imgUrl, e.getMessage());
            return null;
        }

    }

    private WritingEvaluationResult callWithRetry(ChatClient.ChatClientRequestSpec promptspec) {
        int MaxAttempts = 3;
        long backOffDelays = 2000;

        for (int attemp = 1; attemp <= MaxAttempts; attemp ++) {
            try {
                return promptspec.call().entity(WritingEvaluationResult.class, spec -> spec.validateSchema());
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
        throw new RuntimeException("Chấm bài thất bại sau 3 lần gọi Gemini API");
    }
}