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
import java.time.Instant;
import java.util.List;
import java.util.Map;

@Service
@RequiredArgsConstructor
public class ExamAttemptService {
    private final JdbcTemplate db;
    private final ObjectMapper json;
    private final ScoringService scoring;
    private final ExamSnapshots snapshots;

    public enum AttemptMode { PRACTICE, MOCK_EXAM }
    public enum TimerMode { COUNT_UP, COUNT_DOWN }
    public record StartOptions(AttemptMode attemptMode, TimerMode timerMode, Integer timeLimitSeconds) {}
    public record Draft(Long expectedRevision, Map<Long,String> answers) {}
    public record SubmissionRequest(Map<Long,String> answers) {}
    public record Item(long resourceId, long versionId, int position, JsonNode content) {}
    public record ItemView(long resourceId, long versionId, int position, Map<String,Object> content) {}
    public record Progress(long attemptId, String skill, String scope, String title, String status,
                           long draftRevision, Map<Long,String> answers, List<ItemView> items, String reason,
                           boolean restartAvailable, Long submissionId, String attemptMode, TimerMode timerMode, Integer timeLimitSeconds,
                           Instant startedAt, Instant deadlineAt, Instant serverTime) {}
    public record Result(long submissionId, long attemptId, int score, int totalQuestions, Double referenceBand,
                         String skill, String scope, String title, Integer durationSeconds, Instant submittedAt) {}
    public record AttemptSummary(long attemptId, String skill, String scope, long resourceId,
                                 String title, String status, Instant startedAt) {}
    public record Review(Result result, List<ItemView> items, Map<Long,String> answers, Map<Long,String> questionResults) {}
    private record Attempt(long id, String skill, String scope, Long groupId, long resourceId,
                           String title, String status, long revision, JsonNode answers, String mode, Integer limit, Instant start, Instant deadline) {
        boolean expired(Instant now) {
            return status.equals("IN_PROGRESS") && deadline != null && !now.isBefore(deadline);
        }
    }
    private record Group(long versionId, String title,Integer limit) {}
    private record Question(Long id, String answerKey, List<String> alternativeAnswerKeys) implements GradableQuestion {
        @Override public Long getId() { return id; }
        @Override public String getCorrectAnswer() { return answerKey; }
        @Override public String getQuestionText() { return null; }
        @Override public Enum<?> getQuestionType() { return null; }
        @Override public String getOptionsJson() { return null; }
    }

    @Transactional
    public Progress startSingle(String skill, long id, long userId, Long replaceAttemptId, StartOptions options) {
        Long groupId = snapshots.parent(skill,id);
        lockExam(skill,groupId,id);
        var item = publishedItem(skill,id);
        Long resumeId = prepareStart(userId, skill, "SINGLE", id, replaceAttemptId);
        if (resumeId != null) return finishIfDue(resumeId,userId);
        long attemptId = create(userId,skill,"SINGLE",groupId,null,id,item.content().path("title").asText(null),options,null);
        db.update("insert into exam_attempt_items(attempt_id,item_version_id,position) values (?,?,1)",attemptId,item.versionId());
        return progress(find(attemptId,userId,false));
    }

    @Transactional
    public Progress startFull(long id, long userId, Long replaceAttemptId, StartOptions options) {
        String skill = snapshots.lockGroup(id);
        if (!List.of("reading","listening").contains(skill)) throw missing();
        snapshots.lockItems(skill,id,id);
        Group group = publishedGroup(id);
        Long resumeId = prepareStart(userId, skill, "FULL", id, replaceAttemptId);
        if (resumeId != null) return finishIfDue(resumeId,userId);
        long attemptId = create(userId,skill,"FULL",id,group.versionId(),id,group.title(),options,group.limit());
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

    public record CurrentGroup(String title, List<Item> items,Integer mockTimeLimitSeconds) {}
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
        return new CurrentGroup(group.title(),items,skill.equals("reading") ? Integer.valueOf(3600) : group.limit());
    }

    @Transactional(readOnly = true)
    public List<AttemptSummary> inProgress(long userId) {
        return db.query("""
                select id, skill, scope, resource_id, title, status, started_at
                from exam_attempts
                where user_id = ? and status = 'IN_PROGRESS' and (deadline_at is null or deadline_at > statement_timestamp())
                order by started_at desc, id desc
                """, (rs, row) -> new AttemptSummary(rs.getLong("id"), rs.getString("skill"),
                rs.getString("scope"), rs.getLong("resource_id"), rs.getString("title"),
                rs.getString("status"), rs.getTimestamp("started_at").toInstant()), userId);
    }

    private Group publishedGroup(long id) {
        return db.query("""
                select v.id,v.title,v.mock_time_limit_seconds from exam_group_versions v join current_published_exam_groups g on g.group_id=v.group_id
                where v.group_id=? and v.status='PUBLISHED' order by v.revision desc limit 1
                """,(rs,n) -> new Group(rs.getLong(1),rs.getString(2),rs.getObject(3,Integer.class)),id).stream().findFirst().orElseThrow(this::missing);
    }

    @Transactional
    public Progress status(long id, long userId) {
        lockAttempt(id,userId);
        return finishIfDue(id,userId);
    }

    private Progress finishIfDue(long id,long userId) {
        Attempt attempt = find(id,userId,false);
        Instant now = databaseTime();
        if (attempt.expired(now)) {
            submitLocked(userId,null,attempt,now);
            attempt = find(id,userId,false);
        }
        return progress(attempt);
    }

    private Instant databaseTime() {
        return db.queryForObject("select clock_timestamp()",java.sql.Timestamp.class).toInstant();
    }

    @Transactional
    public void submitExpiredBatch() {
        var due = db.queryForList("""
                select id,user_id from exam_attempts where status='IN_PROGRESS' and deadline_at <= statement_timestamp()
                order by deadline_at,id limit 100 for update skip locked
                """);
        Instant now = databaseTime();
        for (var row : due) {
            long userId = ((Number)row.get("user_id")).longValue();
            long id = ((Number)row.get("id")).longValue();
            submitLocked(userId,null,find(id,userId,false),now);
        }
    }

    @Transactional
    public Progress save(long id, long userId, Draft request) {
        Attempt attempt = lockAttempt(id,userId);
        Instant now = databaseTime();
        if (attempt.expired(now)) {
            submitLocked(userId,null,attempt,now);
            return progress(find(id,userId,false));
        }
        requireInProgress(attempt);
        if (request == null || request.expectedRevision() == null || request.answers() == null)
            throw new IllegalArgumentException("Cần expectedRevision và answers.");
        if (request.expectedRevision() != attempt.revision())
            throw new ExamAttemptException("DRAFT_REVISION_CONFLICT","Bản nháp đã được cập nhật.");
        validateAnswers(request.answers(),questions(items(id),attempt.skill()));
        db.update("update exam_attempts set answers=cast(? as jsonb), draft_revision=draft_revision+1 where id=?",
                json.valueToTree(request.answers()).toString(),id);
        return progress(find(id,userId,false));
    }

    @Transactional
    public Result submit(long id, long userId, SubmissionRequest request) {
        Attempt attempt = lockAttempt(id,userId);
        return submitLocked(userId,request,attempt,databaseTime());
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
        return submitLocked(userId,request,attempt,databaseTime());
    }

    private Result submitLocked(long userId, SubmissionRequest request, Attempt attempt, Instant now) {
        long id = attempt.id();
        var questions = questions(items(id),attempt.skill());
        if (attempt.status().equals("SUBMITTED")) return result(id,questions.size());
        requireInProgress(attempt);
        boolean expired = attempt.expired(now);
        if (expired) request = new SubmissionRequest(answers(attempt));
        if (request == null || request.answers() == null) throw new IllegalArgumentException("Cần answers.");
        validateAnswers(request.answers(),questions);
        var graded = scoring.gradeSubmission(questions,request.answers());
        var outcomes = json.createObjectNode();
        for (var row : graded.results()) {
            String answer = row.getUserAnswer();
            String outcome = answer == null || answer.isBlank() ? "BLANK" : row.getIsCorrect() ? "CORRECT" : "INCORRECT";
            outcomes.put(row.getQuestionId().toString(),outcome);
        }
        int score = graded.correctCount();
        Double band = attempt.scope().equals("FULL") && questions.size()==40 ? referenceBand(attempt.skill(),score) : null;
        Instant ended = expired ? attempt.deadline() : now;
        long seconds = Math.max(0,java.time.Duration.between(attempt.start(),ended).getSeconds());
        String answers = json.valueToTree(request.answers()).toString();
        db.update("""
                insert into submissions(user_id,skill_type,reference_id,answer_data,score,status,attempt_id,created_at,duration,
                                        reference_band,question_results,attempt_submitted_at)
                select user_id,skill,case when scope='SINGLE' then resource_id end,?,?,'COMPLETED',id,?,?,?,cast(? as jsonb),?
                from exam_attempts where id=? and user_id=?
                """,answers,score,java.sql.Timestamp.from(ended),seconds,band,outcomes.toString(),java.sql.Timestamp.from(ended),id,userId);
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
        String stored = db.queryForObject("select question_results::text from submissions where id=?",String.class,submissionId);
        return new Review(result(id,questions(items,attempt.skill()).size()),items.stream().map(item -> view(item,true)).toList(),answers(attempt),stored == null ? null : json.convertValue(read(stored),new TypeReference<Map<Long,String>>() {}));
    }

    private Progress progress(Attempt attempt) {
        var notice = db.queryForList("select reason from exam_attempt_notifications where attempt_id=?",String.class,attempt.id());
        var submission = db.queryForList("select id from submissions where attempt_id=?",Long.class,attempt.id());
        boolean restart = attempt.status().equals("CANCELLED_BY_CORRECTION") && canRestart(attempt);
        return new Progress(attempt.id(),attempt.skill(),attempt.scope(),attempt.title(),attempt.status(),
                attempt.revision(),answers(attempt),items(attempt.id()).stream().map(item -> view(item,false)).toList(),
                notice.stream().findFirst().orElse(null),restart,submission.stream().findFirst().orElse(null),
                attempt.mode(),attempt.limit()==null ? TimerMode.COUNT_UP : TimerMode.COUNT_DOWN,attempt.limit(),
                attempt.start(),attempt.deadline(),databaseTime());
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
                select id,skill,scope,group_id,resource_id,title,status,draft_revision,answers::text,attempt_mode,time_limit_seconds,started_at,deadline_at
                from exam_attempts where id=? and user_id=?
                """ + (lock ? " for update" : ""), (rs,n) -> new Attempt(rs.getLong(1),rs.getString(2),
                rs.getString(3),rs.getObject(4,Long.class),rs.getLong(5),rs.getString(6),rs.getString(7),
                rs.getLong(8),read(rs.getString(9)),rs.getString(10),rs.getObject(11,Integer.class),rs.getTimestamp(12).toInstant(),
                rs.getTimestamp(13)==null ? null : rs.getTimestamp(13).toInstant()),id,userId).stream().findFirst().orElseThrow(this::missing);
    }

    // Called with the same exam lock as autosave, submit and publication changes.
    private Long prepareStart(long userId, String skill, String scope, long resourceId, Long replaceAttemptId) {
        List<Long> drafts = db.queryForList("""
                select id from exam_attempts
                where user_id=? and skill=? and scope=? and resource_id=? and status='IN_PROGRESS'
                order by started_at desc, id desc for update
                """, Long.class, userId, skill, scope, resourceId);
        Long current = drafts.isEmpty() ? null : drafts.getFirst();
        if (replaceAttemptId == null) return current;
        if (replaceAttemptId.equals(current) && find(current,userId,false).expired(databaseTime())) return current;
        if (!replaceAttemptId.equals(current))
            throw new ExamAttemptException("DRAFT_CHANGED","Lượt làm dở đã thay đổi. Hãy tải lại danh sách.");

        // Older installations can have several unfinished attempts for this resource.
        for (long draftId : drafts) {
            db.update("delete from exam_attempt_items where attempt_id=?", draftId);
            db.update("delete from exam_attempt_notifications where attempt_id=?", draftId);
            db.update("delete from exam_attempts where id=?", draftId);
        }
        return null;
    }

    private long create(long userId, String skill, String scope, Long groupId, Long groupVersionId, long resourceId, String title, StartOptions options,Integer mockLimit) {
        if (options == null) options = new StartOptions(null,null,null);
        AttemptMode mode = options.attemptMode()==null ? AttemptMode.PRACTICE : options.attemptMode();
        Integer limit = options.timeLimitSeconds();
        if (mode == AttemptMode.MOCK_EXAM) {
            if (!scope.equals("FULL") || options.timerMode()==TimerMode.COUNT_UP || limit!=null)
                throw new IllegalArgumentException("Thi thử chỉ dùng thời lượng của đề nhóm.");
            limit = skill.equals("reading") ? Integer.valueOf(3600) : mockLimit;
            if (limit == null) throw new ExamAttemptException("MOCK_TIME_MISSING","Đề chưa có thời lượng thi thử.");
        } else if (options.timerMode()==TimerMode.COUNT_DOWN) {
            if (limit == null || limit < 1) throw new IllegalArgumentException("Cần thời lượng đếm xuống dương.");
        } else if (limit != null) throw new IllegalArgumentException("Đếm lên không nhận thời lượng.");
        return db.queryForObject("""
                insert into exam_attempts(user_id,skill,scope,group_id,group_version_id,resource_id,title,attempt_mode,time_limit_seconds,started_at,deadline_at)
                select ?,?,?,?,?,?,?,?,?,t,t + cast(? as integer)*interval '1 second' from (select clock_timestamp() t) stamp returning id
                """,Long.class,userId,skill,scope,groupId,groupVersionId,resourceId,title,mode.name(),limit,limit);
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

    private List<Question> questions(List<Item> items, String skill) {
        List<Question> questions = new ArrayList<>();
        for (Item item : items)
            for (var group : item.content().path("questionGroups"))
                for (var q : group.path("questions")) {
                    List<String> alternatives = new ArrayList<>();
                    if ("reading".equals(skill)) {
                        for (var alternative : q.path("alternativeAnswers")) {
                            String key = alternative.path("answerKey").asText(null);
                            if (key != null && !key.isBlank()) alternatives.add(key);
                        }
                    }
                    questions.add(new Question(q.path("id").asLong(),
                            q.path("answer").path("answerKey").asText(null),alternatives));
                }
        return questions;
    }

    private void validateAnswers(Map<Long,String> answers, List<Question> questions) {
        var ids = questions.stream().map(Question::getId).collect(java.util.stream.Collectors.toSet());
        if (!ids.containsAll(answers.keySet())) throw new IllegalArgumentException("Có câu hỏi không thuộc lượt làm.");
    }

    private Result result(long id, int totalQuestions) {
        return db.queryForObject("""
                select s.id,s.score,s.reference_band::float8,a.skill,a.scope,a.title,s.duration,
                       coalesce(s.attempt_submitted_at,s.created_at) from submissions s
                join exam_attempts a on a.id=s.attempt_id where a.id=?
                """,(rs,n) -> new Result(rs.getLong(1),id,rs.getInt(2),totalQuestions,
                rs.getObject(3,Double.class),rs.getString(4),rs.getString(5),rs.getString(6),
                rs.getObject(7,Integer.class),rs.getTimestamp(8).toInstant()),id);
    }

    private double referenceBand(String skill,int score) {
        return db.queryForObject("""
                select band from exam_reference_bands where skill=? and minimum_correct<=?
                order by minimum_correct desc limit 1
                """,Double.class,skill,score);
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
