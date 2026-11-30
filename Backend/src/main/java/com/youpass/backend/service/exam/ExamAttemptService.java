package com.youpass.backend.service.exam;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ObjectNode;
import com.fasterxml.jackson.core.type.TypeReference;
import com.youpass.backend.common.utils.ScoringService;
import com.youpass.backend.entity.GradableQuestion;
import com.youpass.backend.exception.business.ResourceNotFoundException;
import lombok.RequiredArgsConstructor;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Isolation;
import org.springframework.transaction.annotation.Transactional;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;

@Service
@RequiredArgsConstructor
public class ExamAttemptService {
    private final JdbcTemplate db;
    private final ObjectMapper json;
    private final ScoringService scoring;
    private final ExamSnapshots snapshots;

    public record Draft(Long expectedRevision, Map<Long,String> answers) {}
    public record SubmissionRequest(Map<Long,String> answers) {}
    public record Item(long resourceId, long versionId, int position, JsonNode content) {}
    public record ItemView(long resourceId, long versionId, int position, Map<String,Object> content) {}
    public record Progress(long attemptId, String skill, String scope, String title, String status,
                           long draftRevision, Map<Long,String> answers, List<ItemView> items, String reason,
                           boolean restartAvailable, Long submissionId) {}
    public record Result(long submissionId, long attemptId, int score, int totalQuestions) {}
    public record Review(Result result, List<ItemView> items, Map<Long,String> answers) {}
    private record Attempt(long id, String skill, String scope, Long groupId, long resourceId,
                           String title, String status, long revision, JsonNode answers) {}
    private record Group(long versionId, String title) {}
    private record Question(Long id, String answerKey) implements GradableQuestion {
        @Override public Long getId() { return id; }
        @Override public String getCorrectAnswer() { return answerKey; }
        @Override public String getQuestionText() { return null; }
        @Override public Enum<?> getQuestionType() { return null; }
        @Override public String getOptionsJson() { return null; }
    }

    @Transactional
    public Progress startSingle(String skill, long id, long userId) {
        Long groupId = snapshots.parent(skill,id);
        lockExam(skill,groupId,id);
        var item = publishedItem(skill,id);
        long attemptId = create(userId,skill,"SINGLE",groupId,null,id,item.content().path("title").asText(null));
        db.update("insert into exam_attempt_items(attempt_id,item_version_id,position) values (?,?,1)",attemptId,item.versionId());
        return progress(find(attemptId,userId,false));
    }

    @Transactional
    public Progress startFull(long id, long userId) {
        String skill = snapshots.lockGroup(id);
        if (!List.of("reading","listening").contains(skill)) throw missing();
        snapshots.lockItems(skill,id,id);
        Group group = publishedGroup(id);
        long attemptId = create(userId,skill,"FULL",id,group.versionId(),id,group.title());
        db.update("""
                insert into exam_attempt_items(attempt_id,item_version_id,position)
                select ?,item_version_id,position from exam_group_version_items where version_id=?
                """,attemptId,group.versionId());
        return progress(find(attemptId,userId,false));
    }

    @Transactional(readOnly=true)
    public Item currentSingle(String skill, long id) {
        var item = publishedItem(skill,id);
        return new Item(item.resourceId(),item.versionId(),item.position(),studentContent(item.content()));
    }

    public record CurrentGroup(String title, List<Item> items) {}
    public record CatalogueItem(long id, String title) {}

    @Transactional(readOnly=true)
    public List<CatalogueItem> catalogue(String skill) {
        return db.query("""
                select b.id,v.content->>'title' from %s b join exam_item_versions v on v.resource_id=b.id
                where v.skill=? and b.editor_status='PUBLISHED' and v.status='PUBLISHED' order by b.id
                """.formatted(ExamSnapshots.itemTable(skill)),(rs,n) -> new CatalogueItem(rs.getLong(1),rs.getString(2)),skill);
    }

    @Transactional(readOnly=true, isolation=Isolation.REPEATABLE_READ)
    public CurrentGroup currentFull(String skill, long id) {
        var group = publishedGroup(id);
        var items = db.query("""
                select v.resource_id,v.id,i.position,v.content::text from exam_group_version_items i
                join exam_item_versions v on v.id=i.item_version_id where i.version_id=? and v.skill=? order by i.position
                """,(rs,n) -> new Item(rs.getLong(1),rs.getLong(2),rs.getInt(3),studentContent(read(rs.getString(4)))),
                group.versionId(),skill);
        if (items.isEmpty()) throw missing();
        return new CurrentGroup(group.title(),items);
    }

    private Group publishedGroup(long id) {
        return db.query("""
                select v.id,v.title from exam_group_versions v join current_published_exam_groups g on g.group_id=v.group_id
                where v.group_id=? and v.status='PUBLISHED' order by v.revision desc limit 1
                """,(rs,n) -> new Group(rs.getLong(1),rs.getString(2)),id).stream().findFirst().orElseThrow(this::missing);
    }

    @Transactional(readOnly=true, isolation=Isolation.REPEATABLE_READ)
    public Progress status(long id, long userId) {
        return progress(find(id,userId,false));
    }

    @Transactional
    public Progress save(long id, long userId, Draft request) {
        Attempt attempt = lockAttempt(id,userId);
        requireInProgress(attempt);
        if (request == null || request.expectedRevision() == null || request.answers() == null)
            throw new IllegalArgumentException("Cần expectedRevision và answers.");
        if (request.expectedRevision() != attempt.revision())
            throw new ExamAttemptException("DRAFT_REVISION_CONFLICT","Bản nháp đã được cập nhật.");
        validateAnswers(request.answers(),questions(items(id)));
        db.update("update exam_attempts set answers=cast(? as jsonb), draft_revision=draft_revision+1 where id=?",
                json.valueToTree(request.answers()).toString(),id);
        return progress(find(id,userId,false));
    }

    @Transactional
    public Result submit(long id, long userId, SubmissionRequest request) {
        Attempt attempt = lockAttempt(id,userId);
        return submitLocked(userId,request,attempt);
    }

    @Transactional
    public Result submitSingle(String skill, long resourceId, Long attemptId, long userId, SubmissionRequest request) {
        if (attemptId == null) {
            publishedItem(skill,resourceId);
            throw new ExamAttemptException("ATTEMPT_REQUIRED","Hãy bắt đầu lượt làm trước khi nộp.");
        }
        Attempt attempt = lockAttempt(attemptId,userId);
        if (!attempt.scope().equals("SINGLE") || !attempt.skill().equals(skill) || attempt.resourceId()!=resourceId)
            throw missing();
        return submitLocked(userId,request,attempt);
    }

    private Result submitLocked(long userId, SubmissionRequest request, Attempt attempt) {
        long id = attempt.id();
        var questions = questions(items(id));
        if (attempt.status().equals("SUBMITTED")) return result(id,questions.size());
        requireInProgress(attempt);
        if (request == null || request.answers() == null) throw new IllegalArgumentException("Cần answers.");
        validateAnswers(request.answers(),questions);
        int score = scoring.gradeSubmission(questions,request.answers()).correctCount();
        String answers = json.valueToTree(request.answers()).toString();
        db.update("""
                insert into submissions(user_id,skill_type,reference_id,answer_data,score,status,attempt_id,created_at,duration)
                select user_id,skill,case when scope='SINGLE' then resource_id end,?,?,'COMPLETED',id,now(),
                    greatest(0,extract(epoch from clock_timestamp()-started_at))::integer
                from exam_attempts where id=? and user_id=?
                """,answers,score,id,userId);
        db.update("update exam_attempts set status='SUBMITTED', answers=cast(? as jsonb) where id=?",answers,id);
        return result(id,questions.size());
    }

    @Transactional(readOnly=true)
    public Review reviewBySubmission(long submissionId, long userId) {
        return reviewBySubmission(submissionId,userId,null);
    }

    @Transactional(readOnly=true)
    public Review reviewBySubmission(long submissionId, long userId, String skill) {
        var rows = db.queryForList("select attempt_id from submissions where id=? and user_id=? and (cast(? as text) is null or skill_type=?)",
                Long.class,submissionId,userId,skill,skill);
        // The legacy review path has a null attempt_id.
        if (rows.isEmpty()) throw missing();
        Long id = rows.getFirst();
        if (id == null) {
            if (skill != null) return null;
            throw missing();
        }
        var attempt = find(id,userId,false);
        var items = items(id);
        return new Review(result(id,questions(items).size()),items.stream().map(item -> view(item,true)).toList(),answers(attempt));
    }

    private Progress progress(Attempt attempt) {
        var notice = db.queryForList("select reason from exam_attempt_notifications where attempt_id=?",String.class,attempt.id());
        var submission = db.queryForList("select id from submissions where attempt_id=?",Long.class,attempt.id());
        boolean restart = attempt.status().equals("CANCELLED_BY_CORRECTION") && canRestart(attempt);
        return new Progress(attempt.id(),attempt.skill(),attempt.scope(),attempt.title(),attempt.status(),
                attempt.revision(),answers(attempt),items(attempt.id()).stream().map(item -> view(item,false)).toList(),
                notice.stream().findFirst().orElse(null),restart,submission.stream().findFirst().orElse(null));
    }

    private Map<Long,String> answers(Attempt attempt) {
        return json.convertValue(attempt.answers(),new TypeReference<>() {});
    }

    private ItemView view(Item item, boolean review) {
        JsonNode content = review ? item.content() : studentContent(item.content());
        return new ItemView(item.resourceId(),item.versionId(),item.position(),json.convertValue(content,new TypeReference<>() {}));
    }

    private boolean canRestart(Attempt attempt) {
        if (attempt.scope().equals("FULL"))
            return Boolean.TRUE.equals(db.queryForObject("select exists(select from current_published_exam_groups where group_id=?)",
                    Boolean.class,attempt.resourceId()));
        return Boolean.TRUE.equals(db.queryForObject("select exists(select from " + ExamSnapshots.itemTable(attempt.skill())
                + " where id=? and editor_status='PUBLISHED')",Boolean.class,attempt.resourceId()));
    }

    private Attempt lockAttempt(long id, long userId) {
        Attempt target = find(id,userId,false);
        lockExam(target.skill(),target.groupId(),target.resourceId());
        return find(id,userId,true);
    }

    private void lockExam(String skill, Long groupId, long resourceId) {
        if (groupId != null && !skill.equals(snapshots.lockGroup(groupId))) throw missing();
        snapshots.lockItems(skill,groupId,resourceId);
    }

    private Attempt find(long id, long userId, boolean lock) {
        return db.query("""
                select id,skill,scope,group_id,resource_id,title,status,draft_revision,answers::text
                from exam_attempts where id=? and user_id=?
                """ + (lock ? " for update" : ""), (rs,n) -> new Attempt(rs.getLong(1),rs.getString(2),
                rs.getString(3),rs.getObject(4,Long.class),rs.getLong(5),rs.getString(6),rs.getString(7),
                rs.getLong(8),read(rs.getString(9))),id,userId).stream().findFirst().orElseThrow(this::missing);
    }

    private long create(long userId, String skill, String scope, Long groupId, Long groupVersionId, long resourceId, String title) {
        return db.queryForObject("""
                insert into exam_attempts(user_id,skill,scope,group_id,group_version_id,resource_id,title)
                values (?,?,?,?,?,?,?) returning id
                """,Long.class,userId,skill,scope,groupId,groupVersionId,resourceId,title);
    }

    private Item publishedItem(String skill, long id) {
        return db.query("""
                select v.resource_id,v.id,1,v.content::text from exam_item_versions v
                join %s b on b.id=v.resource_id where v.skill=? and v.resource_id=?
                and v.status='PUBLISHED' and b.editor_status='PUBLISHED' order by v.revision desc limit 1
                """.formatted(ExamSnapshots.itemTable(skill)),(rs,n) -> new Item(rs.getLong(1),rs.getLong(2),1,read(rs.getString(4))),
                skill,id).stream().findFirst().orElseThrow(this::missing);
    }

    private List<Item> items(long id) {
        return db.query("""
                select v.resource_id,v.id,i.position,v.content::text from exam_attempt_items i
                join exam_item_versions v on v.id=i.item_version_id where i.attempt_id=? order by i.position
                """,(rs,n) -> new Item(rs.getLong(1),rs.getLong(2),rs.getInt(3),read(rs.getString(4))),id);
    }

    static JsonNode studentContent(JsonNode content) {
        var safe = (ObjectNode) content.deepCopy();
        safe.remove("transcript");
        for (var group : safe.path("questionGroups")) {
            for (var node : group.path("questions"))
                ((ObjectNode)node).remove(List.of("answer","alternativeAnswers","needsAdminReview","warningMessage"));
        }
        return safe;
    }

    private List<Question> questions(List<Item> items) {
        List<Question> questions = new ArrayList<>();
        for (Item item : items)
            for (var group : item.content().path("questionGroups"))
                for (var q : group.path("questions"))
                    questions.add(new Question(q.path("id").asLong(),q.path("answer").path("answerKey").asText(null)));
        return questions;
    }

    private void validateAnswers(Map<Long,String> answers, List<Question> questions) {
        var ids = questions.stream().map(Question::getId).collect(java.util.stream.Collectors.toSet());
        if (!ids.containsAll(answers.keySet())) throw new IllegalArgumentException("Có câu hỏi không thuộc lượt làm.");
    }

    private Result result(long id, int totalQuestions) {
        return db.queryForObject("select id,score from submissions where attempt_id=?",
                (rs,n) -> new Result(rs.getLong(1),id,rs.getInt(2),totalQuestions),id);
    }

    private void requireInProgress(Attempt attempt) {
        switch (attempt.status()) {
            case "CANCELLED_BY_CORRECTION" -> throw new ExamAttemptException("ATTEMPT_CANCELLED","Lượt làm đã dừng do đề được đính chính.");
            case "SUBMITTED" -> throw new ExamAttemptException("ATTEMPT_SUBMITTED","Lượt làm đã nộp.");
            default -> { }
        }
    }

    private JsonNode read(String value) {
        try {
            return json.readTree(value);
        } catch (com.fasterxml.jackson.core.JsonProcessingException e) {
            throw new IllegalStateException("Invalid stored exam data",e);
        }
    }

    private ResourceNotFoundException missing() {
        return new ResourceNotFoundException("Không tìm thấy đề hoặc lượt làm.");
    }
}
