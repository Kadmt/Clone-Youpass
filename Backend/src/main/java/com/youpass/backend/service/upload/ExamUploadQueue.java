package com.youpass.backend.service.upload;

import com.youpass.backend.service.listening.ListeningUploadService;
import com.youpass.backend.service.reading.ReadingUploadService;
import lombok.RequiredArgsConstructor;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;
import java.util.UUID;

@Service
@RequiredArgsConstructor
public class ExamUploadQueue {
    public enum Skill {
        READING("reading_upload_tasks"), LISTENING("listening_upload_tasks");

        final String taskTable;
        Skill(String taskTable) { this.taskTable = taskTable; }
    }

    public record Accepted(String id, String status) {}

    private final JdbcTemplate db;
    private final ExamSourceFiles files;
    private final ReadingUploadService reading;
    private final ListeningUploadService listening;

    @Transactional
    public Accepted accept(Skill skill, UUID key, String filename, String contentType, byte[] bytes,
                           String title, Long targetGroup, Integer mockSeconds) {
        String owner = SecurityContextHolder.getContext().getAuthentication().getName();
        // Serialize the existing per-admin, per-skill quota check and retries.
        db.queryForObject("select pg_advisory_xact_lock(hashtext(?), hashtext(?))",
                Object.class, owner, skill.name());
        if (key != null) {
            var previous = db.query("""
                    select t.id, t.status, (i.filename = ? and i.source_hash = sha256(?)
                      and i.content_type is not distinct from cast(? as text)
                      and i.title is not distinct from cast(? as text)
                      and i.target_group_id is not distinct from cast(? as bigint)
                      and i.mock_seconds is not distinct from cast(? as integer)) as matches
                    from exam_upload_inputs i join %s t on t.id=i.task_id
                    where i.owner_name=? and i.skill=? and i.request_key=?
                    """.formatted(skill.taskTable), (rs, index) -> {
                if (!rs.getBoolean("matches"))
                    throw new IllegalArgumentException("Idempotency-Key đã được dùng cho dữ liệu upload khác.");
                return new Accepted(rs.getString("id"), rs.getString("status"));
            }, filename, bytes, contentType, title, targetGroup, mockSeconds, owner, skill.name(), key);
            if (!previous.isEmpty()) return previous.get(0);
        }
        String id = skill == Skill.READING ? reading.initUploadTask(filename, targetGroup).getId()
                : listening.initUploadTask(filename, targetGroup).getId();
        TransactionSynchronizationManager.registerSynchronization(
                new TransactionSynchronization() {
                    @Override public void afterCompletion(int status) {
                        if (status == STATUS_ROLLED_BACK) files.delete(id);
                    }
                });
        files.save(id, bytes);
        db.update("""
                insert into exam_upload_inputs(task_id,skill,owner_name,request_key,filename,content_type,
                    source_hash,title,target_group_id,mock_seconds) values (?,?,?,?,?,?,sha256(?),?,?,?)
                """, id, skill.name(), owner, key, filename, contentType, bytes, title, targetGroup, mockSeconds);
        return new Accepted(id, "PENDING");
    }
}
