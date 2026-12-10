package com.youpass.backend.service.exam;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ObjectNode;
import com.youpass.backend.dto.listening.upload.ValidationIssueDto;
import com.youpass.backend.exception.business.ResourceNotFoundException;
import lombok.RequiredArgsConstructor;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Isolation;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;
import java.util.Map;

import static com.youpass.backend.service.validation.UploadValidationSupport.hasErrors;

@Service
@RequiredArgsConstructor
public class ExamSnapshots {
    private final JdbcTemplate db;
    private final ObjectMapper json;
    private final ExamEditorValidation validation;

    public enum Scope { GROUP, SINGLE }
    public record Editor(Scope scope, long resourceId, Long examGroupId, long revision, String status,
                         Map<String,Object> content, List<ValidationIssueDto> issues) {}
    private record Snapshot(long revision, Long groupId, String status, String title, String item, long versionId) {}
    private record Item(long versionId, String content) {}

    public void lockDraftGroup(long id, String skill) {
        if (!skill.equals(lockGroup(id))) throw new IllegalArgumentException("Nhóm sai kỹ năng.");
        var states = db.queryForList("select status from exam_group_versions where group_id=? order by revision desc limit 1",
                String.class, id);
        if (!states.isEmpty() && !"DRAFT".equals(states.getFirst()))
            throw new ExamEditConflict("Chỉ được cập nhật nhóm DRAFT.");
    }

    String lockGroup(long id) {
        return db.queryForList("select lower(skill_type) from test_groups where id=? for update", String.class, id)
                .stream().findFirst().orElseThrow(() -> missing(id));
    }

    void lockItems(String skill, Long groupId, long resourceId) {
        String predicate = groupId == null ? "id=?" : "test_group_id=?";
        db.queryForList("select id from " + itemTable(skill) + " where " + predicate + " order by id for update",
                Long.class, groupId == null ? resourceId : groupId);
    }

    Long parent(String skill, long resourceId) {
        var parents = db.queryForList("select test_group_id from " + itemTable(skill) + " where id=?",Long.class,resourceId);
        if (parents.isEmpty()) throw missing(resourceId);
        return parents.getFirst();
    }

    Long lockEditorTarget(String skill, Scope scope, long id) {
        Long groupId = scope == Scope.GROUP ? Long.valueOf(id) : parent(skill,id);
        if (groupId != null && !skill.equals(lockGroup(groupId))) throw missing(id);
        lockItems(skill,groupId,id);
        return groupId;
    }

    public void captureReading(long id) {
        int count = db.update("""
                insert into exam_item_versions(skill,resource_id,revision,exam_group_id,content)
                select 'reading',id,1,test_group_id,content from reading_editor_items where id=?
                """, id);
        if (count != 1) throw missing(id);
    }

    public void captureListening(long id, Long groupId, ObjectNode item) {
        db.update("""
                insert into exam_item_versions(skill,resource_id,revision,exam_group_id,content)
                values ('listening',?,1,?,cast(? as jsonb))
                """, id, groupId, item.toString());
    }

    // Caller holds the group lock, or the exclusive migration lock during initial backfill.
    public void captureGroup(long groupId, boolean classifyLegacy) {
        var group = db.queryForMap("select lower(skill_type) as skill,title from test_groups where id=?", groupId);
        String skill = (String) group.get("skill");
        String title = (String) group.get("title");
        String activeFilter = classifyLegacy ? "" : " and exists (select from " + itemTable(skill)
                + " base where base.id=resource_id and base.editor_status <> 'RETIRED')";
        List<Item> items = db.query("""
                select id,content::text from (
                    select distinct on (resource_id) id,resource_id,content from exam_item_versions
                    where skill=? and exam_group_id=? %s order by resource_id,revision desc
                ) items order by (
                    select m.position from exam_group_version_items m where m.item_version_id=items.id
                    and m.version_id=(select id from exam_group_versions where group_id=? order by revision desc limit 1)
                ) nulls last, (content->>'orderIndex')::bigint nulls last, resource_id
                """.formatted(activeFilter), (rs,n) -> new Item(rs.getLong(1), rs.getString(2)), skill, groupId, groupId);
        var tree = content(skill,title,items);
        boolean publish = classifyLegacy && !hasErrors(validation.validate(skill,true,tree));
        insertMembership(groupId,title,publish ? "PUBLISHED" : "DRAFT",items.stream().map(Item::versionId).toList(),classifyLegacy);
    }

    public void setLatestMockLimit(long groupId,Integer seconds) {
        db.update("""
                update exam_group_versions set mock_time_limit_seconds=? where id=(
                    select id from exam_group_versions where group_id=? order by revision desc limit 1)
                """,seconds,groupId);
    }

    static String itemTable(String skill) {
        return switch (skill) {
            case "reading" -> "reading_passages";
            case "listening" -> "listening_tracks";
            default -> throw new IllegalArgumentException("Kỹ năng không hợp lệ.");
        };
    }

    void saveMembership(long groupId, String title, boolean publish, List<Long> versions) {
        saveMembership(groupId,title,publish ? "PUBLISHED" : "DRAFT",versions);
    }

    void saveMembership(long groupId, String title, String status, List<Long> versions) {
        insertMembership(groupId,title,status,versions,false);
    }

    private void insertMembership(long groupId,String title,String status,List<Long> versions,boolean initialMigration) {
        long versionId = db.queryForObject("""
                insert into exam_group_versions(group_id,revision,title,status)
                select ?,coalesce(max(revision),0)+1,?,? from exam_group_versions where group_id=?
                returning id
                """, Long.class, groupId,title,status,groupId);
        if (!initialMigration) db.update("""
                update exam_group_versions v set mock_time_limit_seconds=p.mock_time_limit_seconds
                from exam_group_versions p where v.id=? and p.group_id=v.group_id and p.revision=v.revision-1
                """,versionId);
        for (int i=0; i<versions.size(); i++)
            db.update("insert into exam_group_version_items(version_id,position,item_version_id) values (?,?,?)",
                    versionId,i+1,versions.get(i));
    }

    @Transactional(readOnly=true, isolation=Isolation.REPEATABLE_READ)
    public Editor get(String skill, Scope scope, long id) {
        boolean full = scope == Scope.GROUP;
        String query = full ? """
                select v.revision,v.group_id,v.status,v.title,null::text,v.id from exam_group_versions v
                join test_groups g on g.id=v.group_id where lower(g.skill_type)=? and g.id=?
                order by v.revision desc limit 1
                """ : """
                select v.revision,v.exam_group_id,b.editor_status,v.content->>'title',v.content::text,v.id
                from exam_item_versions v join %s b on b.id=v.resource_id
                where v.skill=? and v.resource_id=? order by v.revision desc limit 1
                """.formatted(itemTable(skill));
        Snapshot snap = db.query(query,(rs,n) -> new Snapshot(rs.getLong(1),rs.getObject(2,Long.class),
                rs.getString(3),rs.getString(4),rs.getString(5),rs.getLong(6)),skill,id)
                .stream().findFirst().orElseThrow(() -> missing(id));
        var items = full ? db.query("""
                select i.id,i.content::text from exam_group_version_items m
                join exam_item_versions i on i.id=m.item_version_id where m.version_id=? order by m.position
                """,(rs,n) -> new Item(rs.getLong(1),rs.getString(2)),snap.versionId())
                : List.of(new Item(snap.versionId(),snap.item()));
        var tree = content(skill,snap.title(),items);
        if (full && skill.equals("listening")) {
            Integer limit = db.queryForObject("select mock_time_limit_seconds from exam_group_versions where id=?",Integer.class,snap.versionId());
            tree.put("mockTimeLimitSeconds",limit);
        }
        return new Editor(scope,id,snap.groupId(),snap.revision(),snap.status(),
                json.convertValue(tree,new TypeReference<>() {}),validation.validate(skill,full,tree));
    }

    private ObjectNode content(String skill, String title, List<Item> items) {
        var tree = json.createObjectNode().put("examTitle",title);
        var array = tree.putArray(skill.equals("reading") ? "passages" : "tracks");
        try {
            for (Item item : items) array.add(json.readTree(item.content()));
        } catch (JsonProcessingException e) {
            throw new IllegalStateException("Invalid stored exam snapshot",e);
        }
        return tree;
    }

    private ResourceNotFoundException missing(long id) {
        return new ResourceNotFoundException("Không tìm thấy đề thi: " + id);
    }
}
