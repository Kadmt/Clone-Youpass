package com.youpass.backend.service;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.youpass.backend.dto.response.writing.ClaudeEvaluationResult;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.web.client.RestClient;

import static org.junit.jupiter.api.Assertions.*;

class ClaudeAiServiceTest {

    private ClaudeAiService claudeAiService;
    private ObjectMapper objectMapper;

    @BeforeEach
    void setUp() {
        objectMapper = new ObjectMapper();
        RestClient restClient = RestClient.builder().build();
        claudeAiService = new ClaudeAiService(restClient, objectMapper);
    }

    @Test
    void parseEvaluationResult_ValidToolUse_ParsesAndRoundsOverallBand() {
        String mockResponse = """
                {
                  "id": "msg_01ABC",
                  "type": "message",
                  "role": "assistant",
                  "content": [
                    {
                      "type": "tool_use",
                      "id": "toolu_01XYZ",
                      "name": "submit_ielts_evaluation",
                      "input": {
                        "taskResponseScore": 6.5,
                        "coherenceScore": 6.0,
                        "lexicalScore": 7.0,
                        "grammarScore": 6.0,
                        "overallBand": 6.375,
                        "taskResponseFeedback": "Bài viết đã trả lời đủ các yêu cầu của đề.",
                        "coherenceFeedback": "Các đoạn văn có sự liên kết tương đối tốt.",
                        "lexicalFeedback": "Từ vựng đa dạng, có sử dụng collocations.",
                        "grammarFeedback": "Cần chú ý một số lỗi thì hiện tại hoàn thành.",
                        "inlineErrors": [
                          {
                            "original": "people thinks",
                            "replacement": "people think",
                            "type": "GRAMMAR",
                            "explanation": "Chủ ngữ 'people' là danh từ số nhiều nên động từ không chia s."
                          }
                        ],
                        "improvedSample": "Here is an improved Band 8.0 sample essay..."
                      }
                    }
                  ],
                  "stop_reason": "tool_use"
                }
                """;

        ClaudeEvaluationResult result = claudeAiService.parseEvaluationResult(mockResponse);

        assertNotNull(result);
        assertEquals(6.5, result.getTaskResponseScore());
        assertEquals(6.0, result.getCoherenceScore());
        assertEquals(7.0, result.getLexicalScore());
        assertEquals(6.0, result.getGrammarScore());
        // (6.5 + 6.0 + 7.0 + 6.0) / 4 = 6.375 -> Math.round(6.375 * 2) / 2 = 6.5
        assertEquals(6.5, result.getOverallBand());
        assertEquals(1, result.getInlineErrors().size());
        assertEquals("people thinks", result.getInlineErrors().get(0).getOriginal());
        assertEquals("people think", result.getInlineErrors().get(0).getReplacement());
        assertEquals("GRAMMAR", result.getInlineErrors().get(0).getType());
    }

    @Test
    void parseEvaluationResult_MissingToolUse_ThrowsException() {
        String mockResponse = """
                {
                  "id": "msg_01ABC",
                  "type": "message",
                  "role": "assistant",
                  "content": [
                    {
                      "type": "text",
                      "text": "Hello, I cannot evaluate this right now."
                    }
                  ]
                }
                """;

        assertThrows(RuntimeException.class, () -> claudeAiService.parseEvaluationResult(mockResponse));
    }
}
