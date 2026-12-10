package com.youpass.backend.service.vocabulary;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.text.BreakIterator;
import java.util.Locale;
import java.util.regex.Pattern;

/** Offsets use UTF-16, as do DOM text ranges and JavaScript strings. */
record ReadingWordSource(String word, String sentence, int start, String surroundingText) {
    private static final Pattern FIELD = Pattern.compile(
            "/(?:content|title|questionGroups/(?:0|[1-9][0-9]*)/(?:instruction|sharedContent|questions/(?:0|[1-9][0-9]*)/questionText))");
    private static final Pattern OPTION = Pattern.compile(
            "(/questionGroups/(?:0|[1-9][0-9]*)/questions/(?:0|[1-9][0-9]*)/optionsJson)(/.+)");
    static final Pattern WORD = Pattern.compile("[\\p{L}\\p{M}]+(?:[-'’][\\p{L}\\p{M}]+)*");

    static ReadingWordSource resolve(ObjectMapper json,JsonNode content,String path,int offset) {
        if (path==null || path.length()>256) throw invalid();
        JsonNode field;
        var option = OPTION.matcher(path);
        if (option.matches()) {
            JsonNode options = content.at(option.group(1));
            if (options.isTextual()) {
                try { options = json.readTree(options.textValue()); }
                catch (com.fasterxml.jackson.core.JsonProcessingException ex) { throw invalid(); }
            }
            if (options==null) throw invalid();
            field = options.at(option.group(2));
        } else {
            if (!FIELD.matcher(path).matches()) throw invalid();
            field = content.at(path);
        }
        if (!field.isTextual()) throw invalid();
        String text = field.textValue();
        var words = WORD.matcher(text);
        if (offset<0 || offset>=text.length()) throw invalid();
        while (words.find() && words.start()<offset) {
            // Scan full tokens so an offset inside a hyphenated word cannot split it.
        }
        if (!words.hasMatch() || words.start()!=offset) throw invalid();
        var sentences = BreakIterator.getSentenceInstance(Locale.ENGLISH);
        sentences.setText(text);
        int from = sentences.preceding(offset+1);
        int to = sentences.following(offset);
        String context = text.substring(Math.max(0,from-1500),Math.min(text.length(),to+1500));
        if (!path.equals("/content")) {
            String passage = content.path("content").asText("");
            int questionEnd = path.indexOf("/optionsJson");
            String question = questionEnd<0 ? "" : content.at(path.substring(0,questionEnd)+"/questionText").asText("");
            context = String.join("\n",context,question,passage);
        }
        return new ReadingWordSource(words.group(),text.substring(from,to).stripTrailing(),offset-from,context);
    }
    private static IllegalArgumentException invalid() {
        return new IllegalArgumentException("Vị trí từ không hợp lệ trong nội dung Reading.");
    }
}
