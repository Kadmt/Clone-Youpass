package com.youpass.backend.service.vocabulary;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.youpass.backend.exception.business.ResourceNotFoundException;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;

@Service
@RequiredArgsConstructor
@Slf4j
public class VocabularyDictionary {
    private final JdbcTemplate db;
    private final ObjectMapper json;
    private final EnglishDictionary provider;
    private final DictionaryTranslator translator;
    public enum Status { AVAILABLE, PARTIAL, NOT_FOUND, UNAVAILABLE }
    public record Detail(String term,Status status,List<EnglishDictionary.Entry> entries) {}
    private record Target(String term,String partOfSpeech) {}

    public Detail forCard(long user,long id) {
        var terms = db.query("""
                select c.term,case when c.kind='WORD' then l.word_part_of_speech end
                from vocabulary_cards c left join reading_vocabulary_lookups l on l.id=c.lookup_id
                where c.id=? and c.user_id=?
                """,(rs,n)->new Target(rs.getString(1),rs.getString(2)),id,user);
        return resolve(terms);
    }

    public Detail forLookup(long user,long id,ReadingVocabulary.Kind kind) {
        var terms = db.query("""
                select case when ?='WORD' then l.word else l.phrase end,l.word_part_of_speech from reading_vocabulary_lookups l
                where l.id=? and exists (
                    select 1 from exam_attempt_items i join exam_attempts a on a.id=i.attempt_id
                    join submissions s on s.attempt_id=a.id and s.user_id=a.user_id
                    where i.item_version_id=l.version_id and a.user_id=? and a.skill='reading' and a.status='SUBMITTED')
                """,(rs,n)->new Target(rs.getString(1),kind==ReadingVocabulary.Kind.WORD ? rs.getString(2) : null),kind.name(),id,user);
        return resolve(terms);
    }

    private Detail resolve(List<Target> terms) {
        if (terms.isEmpty() || terms.getFirst().term()==null) throw new ResourceNotFoundException("Không tìm thấy mục từ.");
        var target = terms.getFirst();
        var detail = cachedDetail(target.term().strip().toLowerCase(Locale.ROOT));
        if (target.partOfSpeech()==null || detail.entries().isEmpty()) return detail;
        Comparator<EnglishDictionary.Sense> preferred = Comparator.comparing(
                sense -> !target.partOfSpeech().equalsIgnoreCase(sense.partOfSpeech()));
        var ranked = detail.entries().stream().map(e -> new EnglishDictionary.Entry(e.word(),e.pronunciations(),
                e.senses().stream().sorted(preferred).toList(),e.sourceUrls(),e.license()))
                .sorted(Comparator.comparing(e -> e.senses().isEmpty()
                        || !target.partOfSpeech().equalsIgnoreCase(e.senses().getFirst().partOfSpeech()))).toList();
        return new Detail(detail.term(),detail.status(),ranked);
    }

    private Detail cachedDetail(String term) {
        var cached = db.queryForList("""
                select payload::text from vocabulary_dictionary_cache where term=? and expires_at>now()
                """,String.class,term);
        if (!cached.isEmpty()) return decode(cached.getFirst());
        var detail = load(term);
        int minutes = switch(detail.status()) {
            case AVAILABLE -> 30*24*60;
            case NOT_FOUND -> 24*60;
            case PARTIAL -> 5;
            case UNAVAILABLE -> 1;
        };
        try {
            String stored = db.queryForObject("""
                    insert into vocabulary_dictionary_cache(term,payload,expires_at)
                    values (?,?::jsonb,now()+? * interval '1 minute')
                    on conflict(term) do update set payload=excluded.payload, expires_at=excluded.expires_at
                    where vocabulary_dictionary_cache.expires_at<=now()
                      or (excluded.payload->>'status'='AVAILABLE' and vocabulary_dictionary_cache.payload->>'status'<>'AVAILABLE')
                      or (excluded.payload->>'status'='PARTIAL' and vocabulary_dictionary_cache.payload->>'status'='UNAVAILABLE')
                    returning payload::text
                    """,String.class,
                    term,json.writeValueAsString(detail),minutes);
            return decode(stored);
        } catch (org.springframework.dao.EmptyResultDataAccessException concurrent) {
            return decode(db.queryForObject("select payload::text from vocabulary_dictionary_cache where term=?",String.class,term));
        } catch (JsonProcessingException ex) { throw new IllegalStateException(ex); }
    }

    private Detail decode(String payload) {
        try { return json.readValue(payload,Detail.class); }
        catch (JsonProcessingException ex) { throw new IllegalStateException(ex); }
    }

    private Detail load(String term) {
        List<EnglishDictionary.Entry> entries;
        try { entries = provider.fetch(term); }
        catch (RuntimeException ex) {
            log.warn("Dictionary fetch failed ({})",ex.getClass().getSimpleName());
            return new Detail(term,Status.UNAVAILABLE,List.of());
        }
        if (entries.isEmpty()) return new Detail(term,Status.NOT_FOUND,List.of());
        var translated = new ArrayList<EnglishDictionary.Entry>();
        for (var entry : entries) {
            try {
                var senses = translator.translate(term,entry.senses());
                translated.add(new EnglishDictionary.Entry(entry.word(),entry.pronunciations(),senses,entry.sourceUrls(),entry.license()));
            } catch (RuntimeException ex) {
                log.warn("Dictionary translation failed ({})",ex.getClass().getSimpleName());
                translated.addAll(entries.subList(translated.size(),entries.size()));
                return new Detail(term,Status.PARTIAL,translated);
            }
        }
        return new Detail(term,Status.AVAILABLE,translated);
    }
}
