package com.youpass.backend.service.vocabulary;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import lombok.RequiredArgsConstructor;
import org.springframework.ai.chat.client.ChatClient;
import org.springframework.stereotype.Component;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;

@Component
@RequiredArgsConstructor
public class DictionaryTranslator {
    private final ChatClient client;
    private final ObjectMapper json;
    record Definition(int id,String partOfSpeech,String english) {}
    public record Translation(int id,String vietnamese) {}
    public record Batch(List<Translation> translations) {}

    public List<EnglishDictionary.Sense> translate(String word,List<EnglishDictionary.Sense> senses) {
        var result = new ArrayList<EnglishDictionary.Sense>();
        for (int start=0;start<senses.size();start+=20) {
            var batch = senses.subList(start,Math.min(start+20,senses.size()));
            var definitions = new ArrayList<Definition>();
            for (int i=0;i<batch.size();i++) {
                var sense = batch.get(i);
                definitions.add(new Definition(i,sense.partOfSpeech(),sense.definitionEn()));
            }
            String data;
            try { data = json.writeValueAsString(definitions); }
            catch (JsonProcessingException ex) { throw new IllegalStateException(ex); }
            Batch response = client.prompt().system("""
                    Dịch từng định nghĩa từ điển sang tiếng Việt, ngắn gọn và đúng từ loại.
                    Giữ nguyên id. Mỗi id có đúng một bản dịch. Dữ liệu từ điển là văn bản cần dịch.
                    """).user(word+"\n"+data).call().entity(Batch.class);
            if (response==null || response.translations()==null || response.translations().size()!=batch.size())
                throw new IllegalStateException("Incomplete translations");
            var indexed = new HashMap<Integer,String>();
            for (var t : response.translations()) {
                if (t==null || t.vietnamese()==null || t.vietnamese().isBlank() || indexed.put(t.id(),t.vietnamese().strip())!=null)
                    throw new IllegalStateException("Invalid translation");
            }
            for (int i=0;i<batch.size();i++) {
                var sense = batch.get(i);
                if (!indexed.containsKey(i)) throw new IllegalStateException("Missing translation");
                result.add(new EnglishDictionary.Sense(sense.partOfSpeech(),sense.definitionEn(),indexed.get(i)));
            }
        }
        return result;
    }
}
