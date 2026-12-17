package com.youpass.backend.service.upload;

import com.youpass.backend.PostgresIntegrationTest;
import com.youpass.backend.service.extraction.DocumentExtractionManager;
import com.youpass.backend.service.listening.ListeningAiParserService;
import com.youpass.backend.service.reading.ReadingAiParserService;
import org.junit.jupiter.api.io.TempDir;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.context.DynamicPropertyRegistry;
import java.nio.file.Path;
import org.junit.jupiter.api.condition.EnabledIfEnvironmentVariable;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.test.context.bean.override.mockito.MockitoBean;

import java.util.List;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

@SpringBootTest(properties = "app.upload.initial-delay-ms=3600000")
@EnabledIfEnvironmentVariable(named="EXAM_TEST_DATABASE_URL", matches="jdbc:postgresql:.+")
class ExamUploadRecoveryPostgresTest extends PostgresIntegrationTest {
    @Autowired ExamUploadQueue queue;
    @Autowired ExamUploadWorker worker;
    @Autowired ExamSources sources;
    @Autowired JdbcTemplate db;
    @MockitoBean DocumentExtractionManager extractor;
    @MockitoBean ReadingAiParserService reading;
    @MockitoBean ListeningAiParserService listening;
    @TempDir static Path directory;
    @DynamicPropertySource static void sourceDirectory(DynamicPropertyRegistry properties) {
        properties.add("app.upload.source-dir", () -> directory.toString());
    }

    @ParameterizedTest
    @EnumSource(ExamUploadQueue.Skill.class)
    void resumesInterruptedTaskAndReusesCompletedPreview(ExamUploadQueue.Skill skill) throws Exception {
        var key = UUID.randomUUID();
        byte[] bytes = {1, 2};
        Integer seconds = skill == ExamUploadQueue.Skill.LISTENING ? 2350 : null;
        SecurityContextHolder.getContext().setAuthentication(new UsernamePasswordAuthenticationToken(
                "admin", null, List.of(new SimpleGrantedAuthority("ROLE_ADMIN"))));
        try {
            var task = queue.accept(skill, key, "test.docx", null, bytes, "Title", null, seconds);
            assertEquals(task, queue.accept(skill, key, "test.docx", null, bytes, "Title", null, seconds));
            assertThrows(IllegalArgumentException.class, () ->
                    queue.accept(skill, key, "test.docx", null, new byte[]{3}, "Title", null, seconds));
            db.update("update " + skill.taskTable + " set status='PROCESSING' where id=?", task.id());
            when(extractor.extractText(any(), eq("test.docx"), isNull())).thenAnswer(call -> {
                java.io.InputStream source = call.getArgument(0);
                assertArrayEquals(bytes, source.readAllBytes());
                return "Document";
            });
            worker.processNext();
            String preview = db.queryForObject("select preview_data_json from " + skill.taskTable + " where id=?",
                    String.class, task.id());
            assertNotNull(preview);
            assertTrue(preview.contains("Title"));
            if (seconds != null) assertTrue(preview.contains("2350"));
            // Simulate loss of the queue acknowledgment after the preview committed.
            db.update("update exam_upload_inputs set finished=false where task_id=?", task.id());
            worker.processNext();
            verify(extractor, times(1)).extractText(any(), anyString(), isNull());
            assertEquals(new ExamUploadQueue.Accepted(task.id(), "COMPLETED"),
                    queue.accept(skill, key, "test.docx", null, bytes, "Title", null, seconds));
            assertEquals(0, db.queryForObject("select count(*) from test_groups", Integer.class));
            String name = skill.name().toLowerCase(java.util.Locale.ROOT);
            assertArrayEquals(bytes, sources.download(name, task.id()).bytes());
            assertTrue(db.queryForObject("select source_bytes is null from exam_upload_inputs where task_id=?", Boolean.class, task.id()));
            sources.link(name, task.id(), null, List.of(11L, 12L));
            sources.published(name, 11L);
            db.update("update exam_upload_items set published_at=now()-interval '10 days' where task_id=? and resource_id=11",task.id());
            sources.purgeDue();
            assertArrayEquals(bytes, sources.download(name, task.id()).bytes());
            sources.published(name, 12L);
            assertThrows(com.youpass.backend.service.exam.ExamEditConflict.class, () -> sources.remove(name,task.id()));
            db.update("update exam_upload_items set published_at=now()-interval '8 days' where task_id=?",task.id());
            assertThrows(com.youpass.backend.exception.business.ResourceNotFoundException.class, () -> sources.download(name,task.id()));
            sources.purgeDue();
            assertFalse(java.nio.file.Files.exists(directory.resolve(task.id()+".docx")));
            assertEquals(task.id(),queue.accept(skill,key,"test.docx",null,bytes,"Title",null,seconds).id());
            var draft = queue.accept(skill,null,"new.docx",null,bytes,"Title",null,seconds);
            worker.processNext();
            sources.remove(name,draft.id());
            sources.purgeDue();
            assertFalse(java.nio.file.Files.exists(directory.resolve(draft.id()+".docx")));
        } finally {
            SecurityContextHolder.clearContext();
        }
    }
}
