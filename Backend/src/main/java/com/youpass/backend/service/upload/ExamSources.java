package com.youpass.backend.service.upload;

import com.youpass.backend.exception.business.ResourceNotFoundException;
import com.youpass.backend.service.exam.ExamEditConflict;
import com.youpass.backend.service.exam.ExamSnapshots.Scope;
import lombok.RequiredArgsConstructor;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.OffsetDateTime;
import java.util.List;

@Service
@RequiredArgsConstructor
public class ExamSources {
    private final JdbcTemplate db;
    private final ExamSourceFiles files;

    public record Source(String taskId, String filename, OffsetDateTime expiresAt, boolean available) {}
    public record Download(String filename, byte[] bytes) {}

    private static ResourceNotFoundException missing() {
        return new ResourceNotFoundException("Không tìm thấy file nguồn còn khả dụng.");
    }

    // Called in the same transaction that creates the reviewed draft items.
    @Transactional
    public void link(String skill, String taskId, Long groupId, List<Long> items) {
        if (taskId == null) return; // Manual entry and older clients.
        var type = ExamUploadQueue.Skill.valueOf(skill.toUpperCase(java.util.Locale.ROOT));
        var states = db.queryForList("""
                select t.status from exam_upload_inputs i join %s t on t.id=i.task_id
                where i.skill=? and i.task_id=? and i.removed_at is null for update of i
                """.formatted(type.taskTable), String.class, type.name(), taskId);
        if (states.isEmpty()) throw missing();
        if (!"COMPLETED".equals(states.getFirst()))
            throw new ExamEditConflict("Cần đợi bản xem trước hoàn tất.");
        if (Boolean.TRUE.equals(db.queryForObject("select exists(select from exam_upload_items where task_id=?)",
                Boolean.class, taskId))) throw new ExamEditConflict("Bản xem trước đã được xác nhận trước đó.");
        if (groupId != null) db.update("update exam_upload_inputs set source_group_id=? where task_id=?",groupId,taskId);
        for (long item : items)
            db.update("insert into exam_upload_items(skill,resource_id,task_id) values (?,?,?)", skill,item,taskId);
    }

    public void published(String skill, long itemId) {
        db.update("update exam_upload_items set published_at=now() where skill=? and resource_id=? and published_at is null",
                skill,itemId);
    }

    public void groupPublished(long groupId) {
        db.update("""
                update exam_upload_inputs i set group_published_at=now()
                where source_group_id=? and group_published_at is null and exists (
                    select from exam_upload_items l join exam_item_versions v
                      on v.skill=l.skill and v.resource_id=l.resource_id
                    join exam_group_version_items m on m.item_version_id=v.id
                    where l.task_id=i.task_id and m.version_id=(select id from exam_group_versions
                        where group_id=? order by revision desc limit 1))
                """,groupId,groupId);
    }

    public List<Source> list(String skill, Scope scope, long resourceId, long revision) {
        String members = scope == Scope.SINGLE ? """
                select resource_id from exam_item_versions where skill=? and resource_id=? and revision=?
                """ : """
                select v.resource_id from exam_group_versions g join exam_group_version_items m on m.version_id=g.id
                join exam_item_versions v on v.id=m.item_version_id where v.skill=? and g.group_id=? and g.revision=?
                """;
        return db.query("""
                select distinct i.task_id,i.filename,d.expires_at,
                    (i.removed_at is null and (d.expires_at is null or now()<d.expires_at)) as available
                from exam_upload_inputs i join exam_upload_items l on l.task_id=i.task_id
                left join exam_upload_source_deadlines d on d.task_id=i.task_id
                where l.resource_id in (%s) and l.skill=? order by i.task_id
                """.formatted(members),(rs,n) -> new Source(rs.getString(1),rs.getString(2),
                rs.getObject(3,OffsetDateTime.class),rs.getBoolean(4)),skill,resourceId,revision,skill);
    }

    @Transactional
    public Download download(String skill, String taskId) {
        return db.query("""
                select i.filename,i.source_bytes from exam_upload_inputs i
                left join exam_upload_source_deadlines d on d.task_id=i.task_id
                where i.task_id=? and lower(i.skill)=? and i.removed_at is null
                  and (d.expires_at is null or d.expires_at>now()) for share of i
                """,(rs,n) -> {
            byte[] legacy = rs.getBytes(2);
            return new Download(rs.getString(1), legacy == null ? files.read(taskId) : legacy);
        }, taskId, skill).stream().findFirst().orElseThrow(ExamSources::missing);
    }

    @Transactional
    public void remove(String skill, String taskId) {
        var states = db.queryForList("""
                select finished from exam_upload_inputs where task_id=? and lower(skill)=? for update
                """, Boolean.class,taskId,skill);
        if (states.isEmpty()) throw missing();
        if (!states.getFirst()) throw new ExamEditConflict("Task đang xử lý.");
        if (Boolean.TRUE.equals(db.queryForObject("""
                select exists(select from exam_upload_items where task_id=? and published_at>now()-interval '168 hours')
                    or exists(select from exam_upload_inputs where task_id=? and group_published_at>now()-interval '168 hours')
                """,Boolean.class,taskId,taskId))) throw new ExamEditConflict("Nguồn đã phát hành được giữ theo thời hạn.");
        db.update("update exam_upload_inputs set removed_at=coalesce(removed_at,now()) where task_id=?",taskId);
    }

    @Scheduled(fixedDelayString="${app.upload.cleanup-ms:60000}")
    @Transactional
    public void purgeDue() {
        var ids = db.queryForList("""
                select i.task_id from exam_upload_inputs i left join exam_upload_source_deadlines d on d.task_id=i.task_id
                where not i.purged and (i.removed_at is not null or d.expires_at<=now())
                order by i.received_at limit 50 for update of i skip locked
                """,String.class);
        for (String id : ids) {
            files.delete(id);
            db.update("update exam_upload_inputs set removed_at=coalesce(removed_at,now()), purged=true, source_bytes=null where task_id=?",id);
        }
    }
}
