package com.youpass.backend.service;

import com.youpass.backend.service.rag.RagRetrieveService;
import com.youpass.backend.service.writing.WritingAiService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.ai.chat.client.ChatClient;
import org.springframework.ai.document.Document;

import java.util.Collections;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.mock;

class GoogleAiServiceTest {

    private WritingAiService googleAiService;

    @BeforeEach
    void setUp() {
        ChatClient chatClient = mock(ChatClient.class);
        RagRetrieveService retrieveService= mock(RagRetrieveService.class);
        googleAiService = new WritingAiService(chatClient, retrieveService);
    }

    @Test
    void buildRagContext_BothEmpty_ContainsDefaultMessages() {
        String result = googleAiService.buildRagContext(Collections.emptyList(), Collections.emptyList());

        assertTrue(result.contains("Không tìm thấy bài mẫu phù hợp."));
        assertTrue(result.contains("Không tìm thấy tài liệu từ vựng phù hợp."));
        assertFalse(result.contains("Koông"));
    }

    @Test
    void buildRagContext_WithEssaysAndVocabs_BuildsCorrectContext() {
        List<Document> sampleEssays = List.of(
                new Document("Sample essay 1 content"),
                new Document("Sample essay 2 content")
        );
        List<Document> sampleVocabs = List.of(
                new Document("Vocab 1: ubiquitous"),
                new Document("Vocab 2: pernicious")
        );

        String result = googleAiService.buildRagContext(sampleEssays, sampleVocabs);

        assertTrue(result.contains("[BÀI MẪU]"));
        assertTrue(result.contains("Sample essay 1 content"));
        assertTrue(result.contains("Sample essay 2 content"));
        assertTrue(result.contains("Vocab 1: ubiquitous"));
        assertTrue(result.contains("Vocab 2: pernicious"));
        assertFalse(result.contains("Không tìm thấy bài mẫu phù hợp."));
        assertFalse(result.contains("Không tìm thấy tài liệu từ vựng phù hợp."));
    }

    @Test
    void buildRagContext_EssaysEmptyVocabPresent_DisplaysVocabCorrectly() {
        List<Document> sampleVocabs = List.of(new Document("Vocab: ubiquitous"));

        String result = googleAiService.buildRagContext(Collections.emptyList(), sampleVocabs);

        assertTrue(result.contains("Không tìm thấy bài mẫu phù hợp."));
        assertTrue(result.contains("Vocab: ubiquitous"));
        assertFalse(result.contains("Không tìm thấy tài liệu từ vựng phù hợp."));
    }
}
