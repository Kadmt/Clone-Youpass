package com.youpass.backend.service.vocabulary;

import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

class ReadingWordSourceTest {
    private final ObjectMapper json = new ObjectMapper();

    @Test
    void usesTheClickedOccurrenceAndSeparatesQuestionsFromAnswers() {
        var content = json.createObjectNode().put("content","They bear fruit. Firms bear the cost.");
        var question = content.putArray("questionGroups").addObject().putArray("questions").addObject()
                .put("optionsJson","{\"A\":\"bear the cost\"}").put("questionText","Who pays?");
        question.putObject("answer").put("answerKey","bear");
        String path = "/questionGroups/0/questions/0/";
        var word = ReadingWordSource.resolve(json,content,"/content",23);
        assertEquals("Firms bear the cost.",word.sentence());
        assertEquals(6,word.start());
        var option = ReadingWordSource.resolve(json,content,path+"optionsJson/A",0);
        assertEquals("bear",option.word());
        assertTrue(option.surroundingText().contains("Who pays?"));
        assertTrue(option.surroundingText().contains("They bear fruit."));
        assertThrows(IllegalArgumentException.class,() -> ReadingWordSource.resolve(json,content,path+"answer/answerKey",0));
        assertThrows(IllegalArgumentException.class,() -> ReadingWordSource.resolve(json,content,"/content",24));
    }
}
