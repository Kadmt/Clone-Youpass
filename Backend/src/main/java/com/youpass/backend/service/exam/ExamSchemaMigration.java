package com.youpass.backend.service.exam;

import lombok.RequiredArgsConstructor;
import org.springframework.beans.factory.SmartInitializingSingleton;
import org.springframework.core.io.ClassPathResource;
import org.springframework.jdbc.core.ConnectionCallback;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.datasource.init.ScriptUtils;
import org.springframework.stereotype.Component;
import org.springframework.transaction.support.TransactionTemplate;

/** Runs after Hibernate has created the base tables and before the server accepts requests. */
@Component
@RequiredArgsConstructor
public class ExamSchemaMigration implements SmartInitializingSingleton {
    private final JdbcTemplate db;
    private final TransactionTemplate transactions;
    private final ExamSnapshots snapshots;

    @Override
    public void afterSingletonsInstantiated() {
        transactions.executeWithoutResult(status -> {
            db.execute("select pg_advisory_xact_lock(2026112801)");
            db.execute("create table if not exists exam_schema_migrations (version integer primary key, applied_at timestamptz default now())");
            if (!applied(1)) {
                script("V1__exam_editor.sql");
                for (long id : db.queryForList("select id from test_groups where lower(skill_type) in ('reading','listening') order by id",Long.class))
                    snapshots.captureGroup(id,true);
                db.update("insert into exam_schema_migrations(version) values (1)");
            }
            if (!applied(2)) {
                script("V2__draft_corrections.sql");
                db.update("insert into exam_schema_migrations(version) values (2)");
            }
            if (!applied(3)) {
                script("V3__exam_attempts.sql");
                db.update("insert into exam_schema_migrations(version) values (3)");
            }
            if (!applied(4)) {
                script("V4__streak_submission_dates.sql");
                db.update("insert into exam_schema_migrations(version) values (4)");
            }
            if (!applied(5)) {
                script("V5__exam_retirement.sql");
                db.update("insert into exam_schema_migrations(version) values (5)");
            }
            if (!applied(6)) {
                script("V6__refresh_sessions.sql");
                db.update("insert into exam_schema_migrations(version) values (6)");
            }
            if (!applied(7)) {
                script("V7__learning_activity.sql");
                db.update("insert into exam_schema_migrations(version) values (7)");
            }
            if (!applied(8)) {
                script("V8__dictionary_cache.sql");
                db.update("insert into exam_schema_migrations(version) values (8)");
            }
            if (!applied(9)) {
                script("V9__attempt_timers_and_results.sql");
                db.update("insert into exam_schema_migrations(version) values (9)");
            }
            if (!applied(10)) {
                script("V10__submission_history_indexes.sql");
                db.update("insert into exam_schema_migrations(version) values (10)");
            }
            if (!applied(11)) {
                script("V11__writing_grading_queue.sql");
                db.update("insert into exam_schema_migrations(version) values (11)");
            }
            if (!applied(12)) {
                script("V12__exam_upload_queue.sql");
                db.update("insert into exam_schema_migrations(version) values (12)");
            }
            if (!applied(13)) {
                script("V13__upload_sources.sql");
                db.update("insert into exam_schema_migrations(version) values (13)");
            }
        });
    }

    private boolean applied(int version) {
        return Boolean.TRUE.equals(db.queryForObject(
                "select exists(select from exam_schema_migrations where version=?)", Boolean.class, version));
    }

    private void script(String name) {
        db.execute((ConnectionCallback<Void>) connection -> {
            ScriptUtils.executeSqlScript(connection, new ClassPathResource("db/migration/" + name));
            return null;
        });
    }
}
