package com.youpass.backend.service.exam;

import com.fasterxml.jackson.annotation.JsonUnwrapped;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ObjectNode;
import com.youpass.backend.enums.SeverityLevel;
import com.youpass.backend.service.upload.ExamSources;
import lombok.RequiredArgsConstructor;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.*;
import static com.youpass.backend.service.validation.UploadValidationSupport.normalizeAnswerKey;

@Service
@RequiredArgsConstructor
public class DraftExamWriter {
    private final JdbcTemplate db;
    private final ObjectMapper json;
    private final ExamSnapshots snapshots;
    private final ExamSources sources;
    private final ExamEditorValidation validation;
    private final ExamEditTree trees;
    private final ExamCorrectionImpact impact;

    @org.springframework.beans.factory.annotation.Value("${app.exams.published-corrections-enabled:false}")
    private boolean publishedCorrectionsEnabled;

    public record Request(Long expectedRevision, String correctionReason, Map<String,Object> content) {}
    public record Result(@JsonUnwrapped ExamSnapshots.Editor editor, int cancelledAttempts) {}
    private record Member(long id, long versionId, String status) {}

    @Transactional
    public Result update(String skill, ExamSnapshots.Scope scope, long id, Request request, String admin) {
        if (request == null || request.expectedRevision() == null || request.expectedRevision() < 1)
            throw ExamEditTree.invalid("expectedRevision","Thiếu revision hợp lệ.");
        if (request.correctionReason() == null || request.correctionReason().isBlank())
            throw ExamEditTree.invalid("correctionReason","Cần lý do đính chính.");
        if (request.content() == null) throw ExamEditTree.invalid("content","Thiếu cây đề thi.");

        boolean full = scope == ExamSnapshots.Scope.GROUP;
        String table = ExamSnapshots.itemTable(skill);
        Long groupId = snapshots.lockEditorTarget(skill,scope,id);
        List<Member> members = lockItems(skill, table, groupId, id);
        var current = snapshots.get(skill,scope,id);
        requireEditable(current.status());
        var group = groupId == null ? null : full ? current : snapshots.get(skill,ExamSnapshots.Scope.GROUP,groupId);
        boolean publishedGroup = group != null && "PUBLISHED".equals(group.status());
        if (publishedGroup && !publishedCorrectionsEnabled) throw protectedExam();
        if (request.expectedRevision() != current.revision()) throw new ExamEditConflict("Revision đã cũ. Hãy tải lại đề.");

        ObjectNode source = json.valueToTree(current.content());
        ObjectNode input = json.valueToTree(request.content());
        if (source.has("mockTimeLimitSeconds") && !input.has("mockTimeLimitSeconds"))
            input.set("mockTimeLimitSeconds",source.get("mockTimeLimitSeconds"));
        if (source.equals(input)) return new Result(current,0);
        trees.prepare(skill,scope,input,source);
        String field = skill.equals("reading") ? "passages" : "tracks";
        var issues = validation.validate(skill,full,input).stream()
                .filter(i -> i.getSeverity() == SeverityLevel.ERROR)
                .filter(i -> publishedGroup || !Set.of("FULL_PART_COUNT","FULL_QUESTION_COUNT","FULL_NUMBER_SEQUENCE").contains(i.getCode()))
                .filter(i -> publishedGroup || !(full && i.getCode().equals("COLLECTION_EMPTY") && i.getFieldPath().equals("content." + field)))
                .toList();
        if (!issues.isEmpty()) throw new ExamEditValidationException(issues);
        if (trees.comparable(source).equals(trees.comparable(input))) return new Result(current,0);

        Map<Long,Member> existing = new HashMap<>();
        for (Member m : members) existing.put(m.id(),m);
        Map<Long,JsonNode> originals = new HashMap<>();
        for (var old : source.path(field)) originals.put(old.path("id").longValue(),old);
        Map<Long,Long> replacements = new HashMap<>();
        List<Long> membership = new ArrayList<>();
        List<Long> newOrder = new ArrayList<>();
        List<Long> oldOrder = new ArrayList<>();
        for (var old : source.path(field)) oldOrder.add(old.path("id").longValue());
        Set<Long> withdrawnItems = new LinkedHashSet<>();
        for (JsonNode node : input.path(field)) {
            ObjectNode item = (ObjectNode) node;
            long itemId = item.path("id").asLong(0);
            JsonNode old = originals.remove(itemId);
            Member member = existing.get(itemId);
            if (old != null && trees.comparable(old).equals(trees.comparable(item))) {
                membership.add(member.versionId());
                newOrder.add(itemId);
                continue;
            }
            if (member != null) requireEditable(member.status());
            if (old == null) itemId = createIdentity(skill,groupId,item);
            if (old != null) withdrawnItems.addAll(impact.itemVersions(skill,itemId,old,item));
            boolean publishItem = publishedGroup || member != null && "PUBLISHED".equals(member.status());
            if (publishItem) {
                db.update("update exam_item_versions set status='SUPERSEDED' where skill=? and resource_id=? and status='PUBLISHED'",skill,itemId);
                db.update("update " + table + " set editor_status='PUBLISHED' where id=?",itemId);
            }
            long versionId = appendVersion(skill,itemId,groupId,item,publishItem);
            membership.add(versionId);
            newOrder.add(itemId);
            replacements.put(itemId,versionId);
        }
        for (long removed : originals.keySet()) {
            requireEditable(existing.get(removed).status());
            withdrawnItems.addAll(impact.itemVersions(skill,removed,originals.get(removed),null));
            db.update("update " + table + " set editor_status='RETIRED' where id=?",removed);
        }

        String reason = request.correctionReason().trim();
        List<Long> withdrawnGroups = groupId == null ? List.of() :
                impact.affectedGroups(groupId,full ? oldOrder : List.of(),full ? newOrder : List.of(),withdrawnItems);
        if (full) {
            String title = input.path("examTitle").asText();
            db.update("update test_groups set title=? where id=?",title,groupId);
            saveGroup(groupId,title,publishedGroup,membership);
            if (input.has("mockTimeLimitSeconds")) {
                var limit = input.get("mockTimeLimitSeconds");
                snapshots.setLatestMockLimit(groupId,limit.isNull() ? null : limit.intValue());
            }
        } else if (groupId != null) {
            // Preserve the current GROUP order, substituting only the edited item's version.
            List<Long> versions = db.query("""
                    select i.resource_id,i.id from exam_group_version_items m join exam_item_versions i on i.id=m.item_version_id
                    where m.version_id=(select id from exam_group_versions where group_id=? order by revision desc limit 1)
                    order by m.position
                    """,(rs,n) -> replacements.getOrDefault(rs.getLong(1),rs.getLong(2)),groupId);
            saveGroup(groupId,db.queryForObject("select title from test_groups where id=?",String.class,groupId),publishedGroup,versions);
            if (publishedGroup) {
                var groupIssues = snapshots.get(skill,ExamSnapshots.Scope.GROUP,groupId).issues().stream()
                        .filter(i -> i.getSeverity() == SeverityLevel.ERROR).toList();
                if (!groupIssues.isEmpty()) throw new ExamEditValidationException(groupIssues);
            }
        }
        int cancelled = impact.withdrawAndCancel(withdrawnItems,withdrawnGroups,reason);
        var result = snapshots.get(skill,scope,id);
        db.update("insert into exam_corrections(skill,scope,resource_id,revision,corrected_by,reason) values (?,?,?,?,?,?)",
                skill,scope.name(),id,result.revision(),admin,reason);
        return new Result(result,cancelled);
    }

    private void saveGroup(long id, String title, boolean published, List<Long> versions) {
        if (published) db.update("update exam_group_versions set status='SUPERSEDED' where group_id=? and status='PUBLISHED'",id);
        snapshots.saveMembership(id,title,published,versions);
    }

    private List<Member> lockItems(String skill, String table, Long groupId, long id) {
        String target = groupId == null ? "b.id=?" : "b.test_group_id=?";
        String query = """
                select b.id,v.id,b.editor_status from %s b join lateral (
                    select id from exam_item_versions where skill=? and resource_id=b.id order by revision desc limit 1
                ) v on true where %s order by b.id
                """.formatted(table,target);
        return db.query(query,(rs,n) -> new Member(rs.getLong(1),rs.getLong(2),rs.getString(3)),
                skill,groupId == null ? id : groupId);
    }

    private long createIdentity(String skill, Long groupId, ObjectNode item) {
        String title = item.path("title").textValue();
        int order = item.path("orderIndex").intValue();
        if (skill.equals("reading"))
            return db.queryForObject("insert into reading_passages(test_group_id,title,order_index,content) values (?,?,?,?) returning id",
                    Long.class,groupId,title,order,item.path("content").textValue());
        return db.queryForObject("insert into listening_tracks(test_group_id,title,order_index,audio_url,transcript) values (?,?,?,?,?) returning id",
                Long.class,groupId,title,order,item.path("audioUrl").textValue(),item.path("transcript").textValue());
    }

    private long appendVersion(String skill, long id, Long groupId, ObjectNode item, boolean published) {
        boolean reading = skill.equals("reading");
        item.put("id",id);
        for (JsonNode group : item.path("questionGroups")) {
            ((ObjectNode)group).put("id",nodeId(reading ? "reading_question_groups" : null));
            for (JsonNode q : group.path("questions")) {
                ObjectNode question = (ObjectNode) q;
                question.remove(List.of("warningMessage","needsAdminReview"));
                question.put("id",nodeId(reading ? "reading_questions" : "listening_questions"));
                assignAnswer((ObjectNode)question.get("answer"),question,reading);
                for (var alt : question.path("alternativeAnswers")) assignAnswer((ObjectNode)alt,question,reading);
            }
        }
        return db.queryForObject("""
                insert into exam_item_versions(skill,resource_id,exam_group_id,revision,content,status)
                select ?,?,?,coalesce(max(revision),0)+1,cast(? as jsonb),? from exam_item_versions where skill=? and resource_id=?
                returning id
                """,Long.class,skill,id,groupId,item.toString(),published ? "PUBLISHED" : "DRAFT",skill,id);
    }

    private void assignAnswer(ObjectNode answer, ObjectNode question, boolean reading) {
        answer.put("normalizedAnswer", normalizeAnswerKey(answer.path("answerKey").asText(), question.path("questionType").asText()));
        answer.put("id",nodeId(reading ? "reading_answers" : null));
    }

    private long nodeId(String table) {
        if (table == null) return db.queryForObject("select nextval('listening_editor_node_id')",Long.class);
        return db.queryForObject("select nextval(pg_get_serial_sequence(?,'id'))",Long.class,table);
    }

    private ExamEditConflict protectedExam() {
        return new ExamEditConflict("Chỉ được sửa hoặc loại đề nháp.");
    }

    private void requireEditable(String status) {
        if (!"DRAFT".equals(status) && !(publishedCorrectionsEnabled && "PUBLISHED".equals(status)))
            throw protectedExam();
    }

    public record RetirementRequest(Long expectedRevision, String correctionReason) {}
    public record Retirement(long resourceId, ExamSnapshots.Scope scope, long revision, String status, int cancelledAttempts) {}

    @Transactional
    public Retirement retire(String skill, ExamSnapshots.Scope scope, long id, RetirementRequest request, String admin) {
        if (request == null || request.expectedRevision() == null || request.expectedRevision() < 1)
            throw ExamEditTree.invalid("expectedRevision","Thiếu revision hợp lệ.");
        if (request.correctionReason() == null || request.correctionReason().isBlank())
            throw ExamEditTree.invalid("correctionReason","Cần lý do ngừng sử dụng đề.");

        Long groupId = snapshots.lockEditorTarget(skill,scope,id);
        var current = snapshots.get(skill,scope,id);
        if ("RETIRED".equals(current.status())) return new Retirement(id,scope,current.revision(),"RETIRED",0);
        if (current.revision() != request.expectedRevision())
            throw new ExamEditConflict("Revision đã cũ. Hãy tải lại đề.");
        if (scope == ExamSnapshots.Scope.SINGLE && groupId != null)
            throw new ExamEditConflict("Đề đang thuộc nhóm. Hãy bỏ đề bằng PUT GROUP.");
        requireEditable(current.status());

        String table = ExamSnapshots.itemTable(skill);
        var members = lockItems(skill,table,groupId,id).stream().filter(m -> !"RETIRED".equals(m.status())).toList();
        members.forEach(member -> requireEditable(member.status()));
        Set<Long> itemVersions = new LinkedHashSet<>();
        for (var member : members) {
            itemVersions.addAll(db.queryForList("""
                    select id from exam_item_versions where skill=? and resource_id=?
                    and status in ('PUBLISHED','SUPERSEDED')
                    """,Long.class,skill,member.id()));
            db.update("update " + table + " set editor_status='RETIRED' where id=?",member.id());
            db.update("""
                    insert into exam_item_versions(skill,resource_id,revision,exam_group_id,content,status)
                    select skill,resource_id,revision+1,exam_group_id,content,'RETIRED' from exam_item_versions where id=?
                    """,member.versionId());
        }

        List<Long> groupVersions = List.of();
        if (scope == ExamSnapshots.Scope.GROUP) {
            groupVersions = db.queryForList("""
                    select id from exam_group_versions where group_id=? and status in ('PUBLISHED','SUPERSEDED')
                    """,Long.class,id);
            var membership = db.queryForList("""
                    select item_version_id from exam_group_version_items where version_id=(
                        select id from exam_group_versions where group_id=? order by revision desc limit 1)
                    order by position
                    """,Long.class,id);
            snapshots.saveMembership(id,(String)current.content().get("examTitle"),"RETIRED",membership);
        }

        String reason = request.correctionReason().trim();
        int cancelled = impact.withdrawAndCancel(itemVersions,groupVersions,reason);
        long revision = current.revision()+1;
        db.update("""
                insert into exam_corrections(skill,scope,resource_id,revision,corrected_by,reason,action)
                values (?,?,?,?,?,?,'RETIRE')
                """,skill,scope.name(),id,revision,admin,reason);
        return new Retirement(id,scope,revision,"RETIRED",cancelled);
    }

    @Transactional
    public ExamSnapshots.Editor publish(String skill, ExamSnapshots.Scope scope, long id, long expectedRevision) {
        boolean full = scope == ExamSnapshots.Scope.GROUP;
        Long groupId = snapshots.lockEditorTarget(skill,scope,id);
        var current = snapshots.get(skill,scope,id);
        if (current.revision() != expectedRevision) throw new ExamEditConflict("Revision đã cũ. Hãy tải lại đề.");
        if ("PUBLISHED".equals(current.status())) return current;
        if (!"DRAFT".equals(current.status())) throw protectedExam();
        var errors = current.issues().stream().filter(i -> i.getSeverity() == SeverityLevel.ERROR).toList();
        if (!errors.isEmpty()) throw new ExamEditValidationException(errors);

        List<Member> members = lockItems(skill,ExamSnapshots.itemTable(skill),groupId,id);
        Set<Long> ids = new LinkedHashSet<>();
        if (full) {
            JsonNode tree = json.valueToTree(current.content());
            for (var item : tree.path(skill.equals("reading") ? "passages" : "tracks")) ids.add(item.path("id").longValue());
        } else {
            ids.add(id);
        }
        List<Long> versions = new ArrayList<>();
        for (long itemId : ids) {
            Member member = members.stream().filter(m -> m.id()==itemId).findFirst().orElseThrow(this::protectedExam);
            if ("RETIRED".equals(member.status())) throw protectedExam();
            db.update("update exam_item_versions set status='PUBLISHED' where id=?",member.versionId());
            db.update("update " + ExamSnapshots.itemTable(skill) + " set editor_status='PUBLISHED' where id=?",itemId);
            sources.published(skill,itemId);
            versions.add(member.versionId());
        }
        if (full) {
            snapshots.saveMembership(id,(String)current.content().get("examTitle"),true,versions);
            sources.groupPublished(id);
        }
        return snapshots.get(skill,scope,id);
    }
}
