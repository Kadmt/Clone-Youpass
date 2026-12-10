package com.youpass.backend.service.exam;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ObjectNode;
import lombok.RequiredArgsConstructor;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;

import java.util.List;
import java.util.Set;

@Component
@RequiredArgsConstructor
class ExamCorrectionImpact {
    private final JdbcTemplate db;
    private final ObjectMapper json;
    private final ExamEditTree trees;

    List<Long> itemVersions(String skill, long id, JsonNode oldContent, JsonNode replacement) {
        JsonNode previous = comparable(oldContent);
        if (replacement != null && previous.equals(comparable(replacement))) return List.of();
        return db.query("""
                select id,content::text from exam_item_versions
                where skill=? and resource_id=? and status in ('PUBLISHED','SUPERSEDED')
                """,(rs,n) -> new Version(rs.getLong(1),parse(rs.getString(2))),skill,id).stream()
                .filter(version -> replacement == null || previous.equals(comparable(version.content())))
                .map(Version::id).toList();
    }

    List<Long> affectedGroups(long groupId, List<Long> oldOrder, List<Long> newOrder, Set<Long> withdrawnItems) {
        boolean structureChanged = !oldOrder.equals(newOrder);
        return db.queryForList("""
                select id from exam_group_versions where group_id=? and status in ('PUBLISHED','SUPERSEDED')
                """,Long.class,groupId).stream().filter(id -> {
                    var items = db.query("""
                            select i.resource_id,i.id from exam_group_version_items m
                            join exam_item_versions i on i.id=m.item_version_id where m.version_id=? order by m.position
                            """,(rs,n) -> new GroupItem(rs.getLong(1),rs.getLong(2)),id);
                    return (structureChanged && oldOrder.equals(items.stream().map(GroupItem::resourceId).toList()))
                            || items.stream().anyMatch(item -> withdrawnItems.contains(item.versionId()));
                }).toList();
    }

    int withdrawAndCancel(Set<Long> itemVersions, List<Long> groupVersions, String reason) {
        if (itemVersions.isEmpty() && groupVersions.isEmpty()) return 0;
        String itemIds = json.valueToTree(itemVersions).toString();
        String groupIds = json.valueToTree(groupVersions).toString();
        db.update("""
                update exam_item_versions set status='WITHDRAWN'
                where id in (select value::bigint from jsonb_array_elements_text(cast(? as jsonb)))
                """,itemIds);
        db.update("""
                update exam_group_versions set status='WITHDRAWN'
                where id in (select value::bigint from jsonb_array_elements_text(cast(? as jsonb)))
                """,groupIds);
        return db.update("""
                with affected as (
                    select a.id from exam_attempts a where a.status='IN_PROGRESS' and (a.deadline_at is null or a.deadline_at > clock_timestamp()) and (
                        a.group_version_id in (select value::bigint from jsonb_array_elements_text(cast(? as jsonb)))
                        or a.id in (select attempt_id from exam_attempt_items where item_version_id in (
                            select value::bigint from jsonb_array_elements_text(cast(? as jsonb))))
                    )
                    order by a.id for update
                ), cancelled as (
                    update exam_attempts a set status='CANCELLED_BY_CORRECTION'
                    from affected where a.id=affected.id returning a.id
                )
                insert into exam_attempt_notifications(attempt_id,reason) select id,? from cancelled
                """,groupIds,itemIds,reason);
    }

    private JsonNode comparable(JsonNode content) {
        var clean = (ObjectNode) trees.comparable(content);
        clean.remove(List.of("title","orderIndex"));
        removeIds(clean);
        return clean;
    }

    private void removeIds(JsonNode node) {
        if (node instanceof ObjectNode object) object.remove("id");
        node.forEach(this::removeIds);
    }

    private JsonNode parse(String value) {
        try { return json.readTree(value); }
        catch (com.fasterxml.jackson.core.JsonProcessingException e) { throw new IllegalStateException("Invalid stored exam version",e); }
    }

    private record Version(long id, JsonNode content) {}
    private record GroupItem(long resourceId, long versionId) {}
}
