package com.youpass.backend.service;

import com.youpass.backend.dto.response.writing.WritingEvaluationResult;
import com.youpass.backend.entity.WritingPrompt;
import com.youpass.backend.enums.WritingTaskNumber;
import lombok.extern.slf4j.Slf4j;
import org.springframework.ai.chat.client.ChatClient;
import org.springframework.ai.content.Media;
import org.springframework.ai.document.Document;
import org.springframework.ai.vectorstore.SearchRequest;
import org.springframework.ai.vectorstore.VectorStore;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.core.io.ByteArrayResource;
import org.springframework.core.io.ClassPathResource;
import org.springframework.stereotype.Service;
import org.springframework.util.MimeTypeUtils;

import java.io.IOException;
import java.util.List;
import java.util.stream.Collectors;

@Service
@Slf4j
public class GoogleAiService {

    private final ChatClient chatClient;
    private final VectorStore vectorStore;

    public GoogleAiService(@Qualifier("googleAiChatModel") ChatClient chatClient, VectorStore vectorStore) {
        this.chatClient = chatClient;
        this.vectorStore = vectorStore;
    }

    public WritingEvaluationResult evaluateWriting(WritingPrompt prompt, String essay) throws IOException {

        log.info("Starting writing evaluation. promptId={}, task={}", prompt.getId(), prompt.getTaskNumber());

        List<Document> sampleEssays = vectorStore.similaritySearch(
                SearchRequest.builder()
                        .query(prompt.getContent())
                        .topK(2)
                        .similarityThreshold(0.7)
                        .filterExpression("category == 'sample_essay' " +
                                "&& skill == 'writing'" +
                                "&& taskNumber == '" + prompt.getTaskNumber().name() +"'"
                                )
                        .build()
        );

        List<Document> sampleVocabs = vectorStore.similaritySearch(
                SearchRequest.builder()
                        .query(prompt.getContent())
                        .topK(3)
                        .similarityThreshold(0.8)
                        .filterExpression("category == 'vocab'")
                        .build()
        );

        String ragContext = buildRagContext(sampleEssays, sampleVocabs);
        String imageUrl = prompt.getImageUrl();

        var promptSpec = chatClient.prompt()
                .system(system -> system
                        .text("""
                                Bạn là giám khảo IELTS Writing.
                                Hãy đánh giá bài làm theo bốn tiêu chí IELTS phù hợp với task:
                                Task Achievement cho Task 1 hoặc Task Response cho Task 2,
                                Coherence and Cohesion, Lexical Resource, và Grammatical Range and Accuracy.

                                Chấm từng tiêu chí theo bước 0.5.
                                Tính điểm overall theo quy tắc IELTS.
                                Nhận xét bằng tiếng Việt, cụ thể và mang tính xây dựng.
                                Nêu lỗi cụ thể trong bài làm và cách cải thiện.
                                Bài mẫu và từ vựng bên dưới chỉ dùng làm tài liệu tham khảo;
                                không sao chép nguyên văn.

                                === TÀI LIỆU THAM KHẢO ===
                                {rag_context}
                                """)
                )
                .user(user -> user
                        .text("""
                                === ĐỀ BÀI ===
                                Tiêu đề: {topic_title}
                                Nội dung: {topic_content}

                                === BÀI LÀM CỦA HỌC VIÊN ===
                                {essay}
                                """)
                        .param("topic_title", prompt.getTitle())
                        .param("topic_content", prompt.getContent())
                        .param("essay", essay)
                );

        if (prompt.getTaskNumber() == WritingTaskNumber.TASK1
                && imageUrl != null
                && !imageUrl.isBlank()) {

            byte[] imageBytes = new ClassPathResource(imageUrl).getContentAsByteArray();

            promptSpec.user(user -> user
                    .text("""
                            === ĐỀ BÀI ===
                            Tiêu đề: {topic_title}
                            Nội dung: {topic_content}

                            === BÀI LÀM CỦA HỌC VIÊN ===
                            {essay}
                            """)
                    .param("topic_title", prompt.getTitle())
                    .param("topic_content", prompt.getContent())
                    .param("essay", essay)
                    .media(new Media(
                            MimeTypeUtils.IMAGE_PNG,  // hard code fix png image
                            new ByteArrayResource(imageBytes)
                    ))
            );
        }

        WritingEvaluationResult result = promptSpec
                .call()
                .entity(WritingEvaluationResult.class, spec -> spec.validateSchema());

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
}