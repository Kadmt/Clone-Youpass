package com.youpass.backend.service.vocabulary;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.youpass.backend.exception.business.ResourceNotFoundException;
import lombok.RequiredArgsConstructor;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import java.sql.ResultSet;
import java.sql.SQLException;

@Service
@RequiredArgsConstructor
public class ReadingVocabulary {
    private final JdbcTemplate db;
    private final ObjectMapper json;
    private final VocabularyTutor tutor;
    public enum Kind { WORD, PHRASE }
    public record Position(long versionId,String fieldPath,Integer offset) {}
    public record Lookup(long id,String word,String wordMeaning,int wordStart,String sentence,
                         String phrase,String phraseMeaning,Integer phraseStart) {
        public String getDictionaryUrl() { return "/api/vocabulary/lookups/"+id+"/dictionary"; }
    }
    private static final String SOURCE = """
            from submissions s join exam_attempts a on a.id=s.attempt_id and a.user_id=s.user_id
            join exam_attempt_items i on i.attempt_id=a.id join exam_item_versions v on v.id=i.item_version_id
            where s.id=? and s.user_id=? and a.status='SUBMITTED' and a.skill='reading' and v.id=?
            """;

    public Lookup lookup(long user,long submission,Position p) {
        if (p==null || p.offset()==null) throw new IllegalArgumentException("Thiếu vị trí từ.");
        var content = db.queryForList("select v.content::text "+SOURCE,String.class,submission,user,p.versionId())
                .stream().findFirst().orElseThrow(ReadingVocabulary::missing);
        ReadingWordSource source;
        try { source = ReadingWordSource.resolve(json,json.readTree(content),p.fieldPath(),p.offset()); }
        catch (com.fasterxml.jackson.core.JsonProcessingException ex) { throw new IllegalStateException(ex); }
        var cached = db.query("select * from reading_vocabulary_lookups where version_id=? and field_path=? and word_offset=?",
                ReadingVocabulary::row,p.versionId(),p.fieldPath(),p.offset());
        if (!cached.isEmpty()) return cached.getFirst();
        var explanation = tutor.explain(source.word(),source.sentence(),source.start(),source.surroundingText());
        if (explanation==null || empty(explanation.wordMeaning())) throw new VocabularyTutor.Unavailable();
        String phrase = explanation.phrase();
        Integer start = null;
        if (!empty(phrase)) {
            int index = source.sentence().lastIndexOf(phrase,source.start());
            int end = index+phrase.length();
            if (index<0 || end<source.start()+source.word().length()
                    || index>0 && Character.isLetter(source.sentence().codePointBefore(index))
                    || end<source.sentence().length() && Character.isLetter(source.sentence().codePointAt(end))
                    || ReadingWordSource.WORD.matcher(phrase).results().limit(2).count()<2
                    || empty(explanation.phraseMeaning()))
                throw new VocabularyTutor.Unavailable();
            start = index;
        }
        return db.queryForObject("""
                insert into reading_vocabulary_lookups(version_id,field_path,word_offset,sentence,word,word_start,
                    word_meaning,phrase,phrase_start,phrase_meaning,word_part_of_speech) values (?,?,?,?,?,?,?,?,?,?,?)
                on conflict(version_id,field_path,word_offset) do update set word_offset=excluded.word_offset returning *
                """,ReadingVocabulary::row,p.versionId(),p.fieldPath(),p.offset(),source.sentence(),source.word(),
                source.start(),explanation.wordMeaning(),start==null?null:phrase,start,start==null?null:explanation.phraseMeaning(),
                explanation.wordPartOfSpeech());
    }

    public long save(long user,long submission,long lookupId,Kind kind) {
        if (kind==null) throw new IllegalArgumentException("Chọn WORD hoặc PHRASE.");
        var lookup = db.query("select l.* from reading_vocabulary_lookups l where l.id=? and exists(select 1 "
                        +SOURCE.replace("v.id=?","v.id=l.version_id")+")",
                ReadingVocabulary::row,lookupId,submission,user).stream().findFirst().orElseThrow(ReadingVocabulary::missing);
        boolean phrase = kind==Kind.PHRASE;
        if (phrase && lookup.phrase()==null) throw new IllegalArgumentException("Từ này chưa có cụm để lưu.");
        return db.queryForObject("""
                insert into vocabulary_cards(user_id,lookup_id,kind,term,meaning,sentence,highlight_start,source_title)
                select ?,?,?,?,?,?,?,v.content->>'title' from reading_vocabulary_lookups l
                join exam_item_versions v on v.id=l.version_id where l.id=?
                on conflict(user_id,lookup_id,kind) do update set kind=excluded.kind returning id
                """,Long.class,user,lookupId,kind.name(),phrase?lookup.phrase():lookup.word(),
                phrase?lookup.phraseMeaning():lookup.wordMeaning(),lookup.sentence(),
                phrase?lookup.phraseStart():lookup.wordStart(),lookupId);
    }
    private static Lookup row(ResultSet rs,int n) throws SQLException {
        return new Lookup(rs.getLong("id"),rs.getString("word"),rs.getString("word_meaning"),
                rs.getInt("word_start"),rs.getString("sentence"),rs.getString("phrase"),
                rs.getString("phrase_meaning"),rs.getObject("phrase_start",Integer.class));
    }
    private static boolean empty(String s) { return s==null || s.isBlank(); }
    private static ResourceNotFoundException missing() { return new ResourceNotFoundException("Không tìm thấy nguồn Reading đã nộp."); }
}
