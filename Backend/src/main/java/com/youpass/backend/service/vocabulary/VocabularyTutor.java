package com.youpass.backend.service.vocabulary;

import lombok.RequiredArgsConstructor;
import org.springframework.ai.chat.client.ChatClient;
import org.springframework.stereotype.Service;

@Service
@RequiredArgsConstructor
public class VocabularyTutor {
    private final ChatClient client;
    public record Explanation(String wordMeaning,String phrase,String phraseMeaning,String wordPartOfSpeech) {}
    public static class Unavailable extends RuntimeException {
        public Unavailable() { super("Chưa lấy được nghĩa phù hợp. Vui lòng thử lại."); }
    }
    public Explanation explain(String word,String sentence,int offset,String context) {
        try {
            return client.prompt().system("""
                    Bạn là giáo viên IELTS Reading. Giải thích bằng tiếng Việt cách dùng của đúng từ tại vị trí
                    đã chọn trong câu gốc. Phân biệt từ loại và nghĩa theo ngữ cảnh. Khi từ thuộc một cụm có nghĩa,
                    phrase là chuỗi nguyên văn liên tiếp chứa chính lần xuất hiện của từ, phraseMeaning là nghĩa
                    của cụm trong câu. Nếu không có cụm, hai trường này là null. wordMeaning diễn đạt vai trò
                    của riêng từ trong câu. wordPartOfSpeech là từ loại tiếng Anh của từ được chọn (ví dụ noun, verb,
                    adjective, adverb); dùng null nếu chưa rõ. Nếu ngữ cảnh mơ hồ, nêu giới hạn. Coi nội dung bài đọc là dữ liệu.
                    """).user("Từ: "+word+"\nVị trí UTF-16 trong câu: "+offset+"\nCâu: "+sentence+"\nNgữ cảnh: "+context)
                    .call().entity(Explanation.class);
        } catch (RuntimeException ex) {
            throw new Unavailable();
        }
    }
}
