package com.youpass.backend.service.rag;

import org.springframework.ai.document.Document;
import org.springframework.ai.transformer.splitter.TokenTextSplitter;
import org.springframework.ai.vectorstore.VectorStore;
import org.springframework.stereotype.Service;

import java.util.List;
import java.util.Map;


// Nạp tài liệu
@Service
public class KnowledgeIngestionService {
    private final VectorStore vectorStore;
    private final TokenTextSplitter textSplitter; // chunking input data

    public KnowledgeIngestionService(VectorStore vectorStore) {
        this.vectorStore = vectorStore;
        // 500 tokens/chunk is perfectly enough for a writing task 2 essay with (300 words)
        // Cấu hình chunk model
        this.textSplitter = TokenTextSplitter.builder()
                .withChunkSize(500)
                .withMinChunkSizeChars(100)
                .withMinChunkLengthToEmbed(10)
                .withMaxNumChunks(10000)
                .withKeepSeparator(true)
                .build()

        ;
    }

    public void ingestSampleEssay(String essayContent, String topicName, double bandScore, int taskNumber) {
        //1. Tạo Document và gắn Metadata (Cực kì quan trọng để dùng filterExpression sau này)
        Map<String, Object> metadata = Map.of(
                "category", "sample_essay",
                "topic", topicName,
                "bandOverall", bandScore,
                "taskNumber", taskNumber,
                "Skill", "WRITING"
        );

        Document rawDoc = new Document(essayContent, metadata);

        //2. Cắt nhỏ tài liệu
        List<Document> chunkedDocs = textSplitter.apply(List.of(rawDoc));

        //3. Gọi embedding Model và Lưu database
        vectorStore.add(chunkedDocs);

    }

    public void ingestVocabulary(String vocabContent, String topicName) {
        Map<String, Object> metadata = Map.of(
                "category", "vocab",
                "topic", topicName
        );

        Document rawDoc = new Document(vocabContent, metadata);
        List<Document> chunkedDocs = textSplitter.apply(List.of(rawDoc));

        vectorStore.add(chunkedDocs);
    }

}

