package com.youpass.backend.service.upload;

import com.youpass.backend.service.listening.ListeningAsyncUploadService;
import com.youpass.backend.service.reading.ReadingAsyncUploadService;
import lombok.RequiredArgsConstructor;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
@RequiredArgsConstructor
public class ExamUploadWorker {
    private final JdbcTemplate db;
    private final ExamSourceFiles files;
    private final ReadingAsyncUploadService reading;
    private final ListeningAsyncUploadService listening;

    @Transactional
    public void processNext() {
        var jobs = db.query("""
                select * from exam_upload_inputs where (not finished or source_bytes is not null) and removed_at is null order by received_at, task_id
                limit 1 for update skip locked
                """, (rs, n) -> new Job(rs.getString("task_id"), ExamUploadQueue.Skill.valueOf(rs.getString("skill")),
                rs.getString("filename"), rs.getString("content_type"), rs.getBytes("source_bytes"),
                rs.getString("title"), rs.getObject("target_group_id", Long.class), rs.getObject("mock_seconds", Integer.class)));
        if (jobs.isEmpty()) return;
        Job job = jobs.get(0);
        if (job.bytes != null) files.save(job.id, job.bytes); // Migrate V12 rows before releasing their DB copy.
        String status = db.queryForObject("select status from " + job.skill.taskTable + " where id=?", String.class, job.id);
        // The preview may already have committed just before the previous worker stopped.
        if ("PENDING".equals(status) || "PROCESSING".equals(status)) {
            byte[] bytes = files.read(job.id);
            if (job.skill == ExamUploadQueue.Skill.READING) {
                reading.processUploadTaskAsync(job.id, job.filename, job.contentType, bytes, job.title, job.targetGroup);
            } else {
                listening.processUploadTaskAsync(job.id, job.filename, job.contentType, bytes, job.title, job.targetGroup, job.mockSeconds);
            }
        }
        db.update("update exam_upload_inputs set finished=true, source_bytes=null where task_id=?", job.id);
    }

    private record Job(String id, ExamUploadQueue.Skill skill, String filename, String contentType,
                       byte[] bytes, String title, Long targetGroup, Integer mockSeconds) {}
}
