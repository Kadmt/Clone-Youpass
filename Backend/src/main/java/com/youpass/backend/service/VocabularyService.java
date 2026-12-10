package com.youpass.backend.service;


import com.youpass.backend.exception.business.ResourceNotFoundException;
import lombok.RequiredArgsConstructor;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import java.util.*;
import java.time.Instant;

@Service
@RequiredArgsConstructor
public class VocabularyService {
    private final JdbcTemplate db;
    public record Card(long id,String kind,String term,String meaning,String sentence,Integer highlightStart,String sourceTitle) {
        public String getDictionaryUrl() { return "/api/vocabulary/cards/"+id+"/dictionary"; }
    }
    public record Entry(String kind,String term,List<Card> contexts) {}
    public record Session(UUID id,List<Card> cards,List<Long> savedIds,Instant completedAt) {}
    public record Result(List<Long> knownIds,List<Long> savedIds) {}

    private List<Card> cards(long user, UUID session) {
        String filter = session==null ? "" : " and id=any((select card_ids from vocabulary_review_sessions where id=?)::bigint[])";
        Object[] args = session==null ? new Object[]{user} : new Object[]{user,session};
        return db.query("select * from vocabulary_cards where user_id=?"+filter+" order by id",
                (rs,n) -> new Card(rs.getLong("id"),rs.getString("kind"),rs.getString("term"),rs.getString("meaning"),
                        rs.getString("sentence"),rs.getObject("highlight_start",Integer.class),rs.getString("source_title")),args);
    }
    public List<Entry> notebook(long user) {
        record Key(String kind,String normalized) {}
        Map<Key,Entry> entries = new LinkedHashMap<>();
        for (Card c : cards(user,null)) {
            Key key = new Key(c.kind(),c.term().strip().toLowerCase(Locale.ROOT));
            entries.computeIfAbsent(key,k -> new Entry(c.kind(),c.term(),new ArrayList<>())).contexts().add(c);
        }
        return List.copyOf(entries.values());
    }
    @Transactional
    public Session open(long user,UUID id) {
        db.update("""
                insert into vocabulary_review_sessions(id,user_id,card_ids)
                select ?,?,array_agg(id order by id) from vocabulary_cards where user_id=? having count(*)>0
                on conflict(id) do nothing
                """,id,user,user);
        return read(user,id,false);
    }
    private Session read(long user,UUID id,boolean lock) {
        var rows = db.query("select saved_ids,completed_at from vocabulary_review_sessions where id=? and user_id=?"
                +(lock?" for update":""),(rs,n) -> {
            var saved = rs.getArray("saved_ids");
            var completed = rs.getTimestamp("completed_at");
            return new Session(id,List.of(),saved==null?List.of():List.of((Long[])saved.getArray()),
                    completed==null?null:completed.toInstant());
        },id,user);
        if (rows.isEmpty()) throw new ResourceNotFoundException("Không tìm thấy lượt ôn hoặc sổ chưa có thẻ.");
        var state = rows.getFirst();
        return new Session(id,cards(user,id),state.savedIds(),state.completedAt());
    }
    @Transactional
    public Session complete(long user,UUID id,Result result) {
        Session session = read(user,id,true);
        if (result==null || result.knownIds()==null || result.savedIds()==null)
            throw new IllegalArgumentException("Cần đánh giá đủ các thẻ.");
        Set<Long> marked = new HashSet<>(result.knownIds());
        marked.addAll(result.savedIds());
        if (marked.size()!=result.knownIds().size()+result.savedIds().size()
                || marked.size()!=session.cards().size() || !session.cards().stream().allMatch(c -> marked.contains(c.id())))
            throw new IllegalArgumentException("Mỗi thẻ của lượt ôn phải được đánh giá đúng một lần.");
        var saved = result.savedIds().stream().sorted().toList();
        if (session.completedAt()!=null) {
            if (!session.savedIds().equals(saved))
                throw new com.youpass.backend.service.exam.ExamAttemptException("REVIEW_COMPLETED","Lượt ôn đã hoàn tất.");
            return session;
        }
        db.update("update vocabulary_review_sessions set saved_ids=?,completed_at=clock_timestamp() where id=?",
                saved.toArray(Long[]::new),id);
        return read(user,id,false);
    }
}
