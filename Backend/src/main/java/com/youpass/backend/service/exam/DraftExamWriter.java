package com.youpass.backend.service.exam;

import com.fasterxml.jackson.annotation.JsonUnwrapped;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ObjectNode;
import com.youpass.backend.enums.SeverityLevel;
import com.youpass.backend.exception.business.ResourceNotFoundException;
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
    private final ExamEditorValidation validation;
    private final ExamEditTree trees;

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
        Long groupId = full ? Long.valueOf(id) : parent(table,id);
        if (groupId != null) snapshots.lockDraftGroup(groupId,skill);
        List<Member> members = lockItems(skill, table, groupId, id);
        var current = snapshots.get(skill,scope,id);
        if (!"DRAFT".equals(current.status())) throw protectedExam();
        if (request.expectedRevision() != current.revision()) throw new ExamEditConflict("Revision đã cũ. Hãy tải lại đề.");

        ObjectNode source = json.valueToTree(current.content());
        ObjectNode input = json.valueToTree(request.content());
        if (source.equals(input)) return new Result(current,0);
        trees.prepare(skill,scope,input,source);
        String field = skill.equals("reading") ? "passages" : "tracks";
        var issues = validation.validate(skill,full,input).stream()
                .filter(i -> i.getSeverity() == SeverityLevel.ERROR)
                .filter(i -> !Set.of("FULL_PART_COUNT","FULL_QUESTION_COUNT","FULL_NUMBER_SEQUENCE").contains(i.getCode()))
                .filter(i -> !(full && i.getCode().equals("COLLECTION_EMPTY") && i.getFieldPath().equals("content." + field)))
                .toList();
        if (!issues.isEmpty()) throw new ExamEditValidationException(issues);
        if (trees.comparable(source).equals(trees.comparable(input))) return new Result(current,0);

        Map<Long,Member> existing = new HashMap<>();
        for (Member m : members) existing.put(m.id(),m);
        Map<Long,JsonNode> originals = new HashMap<>();
        for (var old : source.path(field)) originals.put(old.path("id").longValue(),old);
        Map<Long,Long> replacements = new HashMap<>();
        List<Long> membership = new ArrayList<>();
        for (JsonNode node : input.path(field)) {
            ObjectNode item = (ObjectNode) node;
            long itemId = item.path("id").asLong(0);
            JsonNode old = originals.remove(itemId);
            Member member = existing.get(itemId);
            if (old != null && trees.comparable(old).equals(trees.comparable(item))) {
                membership.add(member.versionId());
                continue;
            }
            if (member != null && !"DRAFT".equals(member.status())) throw protectedExam();
            if (old == null) itemId = createIdentity(skill,groupId,item);
            long versionId = appendVersion(skill,itemId,groupId,item);
            membership.add(versionId);
            replacements.put(itemId,versionId);
        }
        for (long removed : originals.keySet()) {
            if (!"DRAFT".equals(existing.get(removed).status())) throw protectedExam();
            db.update("update " + table + " set editor_status='RETIRED' where id=?",removed);
        }

        if (full) {
            String title = input.path("examTitle").asText();
            db.update("update test_groups set title=? where id=?",title,groupId);
            snapshots.saveMembership(groupId,title,false,membership);
        } else if (groupId != null) {
            // Preserve the current GROUP order, substituting only the edited item's version.
            List<Long> versions = db.query("""
                    select i.resource_id,i.id from exam_group_version_items m join exam_item_versions i on i.id=m.item_version_id
                    where m.version_id=(select id from exam_group_versions where group_id=? order by revision desc limit 1)
                    order by m.position
                    """,(rs,n) -> replacements.getOrDefault(rs.getLong(1),rs.getLong(2)),groupId);
            snapshots.saveMembership(groupId,db.queryForObject("select title from test_groups where id=?",String.class,groupId),false,versions);
        }
        var result = snapshots.get(skill,scope,id);
        db.update("insert into exam_corrections(skill,scope,resource_id,revision,corrected_by,reason) values (?,?,?,?,?,?)",
                skill,scope.name(),id,result.revision(),admin,request.correctionReason().trim());
        return new Result(result,0);
    }

    private Long parent(String table, long id) {
        var parents = db.queryForList("select test_group_id from " + table + " where id=?",Long.class,id);
        if (parents.isEmpty()) throw new ResourceNotFoundException("Không tìm thấy đề thi: " + id);
        return parents.getFirst();
    }

    private List<Member> lockItems(String skill, String table, Long groupId, long id) {
        String target = groupId == null ? "b.id=?" : "b.test_group_id=?";
        String query = """
                select b.id,v.id,b.editor_status from %s b join lateral (
                    select id from exam_item_versions where skill=? and resource_id=b.id order by revision desc limit 1
                ) v on true where %s order by b.id for update of b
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

    private long appendVersion(String skill, long id, Long groupId, ObjectNode item) {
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
                insert into exam_item_versions(skill,resource_id,exam_group_id,revision,content)
                select ?,?,?,coalesce(max(revision),0)+1,cast(? as jsonb) from exam_item_versions where skill=? and resource_id=?
                returning id
                """,Long.class,skill,id,groupId,item.toString(),skill,id);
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
}
