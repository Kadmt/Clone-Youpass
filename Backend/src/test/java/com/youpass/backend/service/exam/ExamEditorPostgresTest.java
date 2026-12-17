package com.youpass.backend.service.exam;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.youpass.backend.PostgresIntegrationTest;
import com.youpass.backend.security.JwtService;
import com.youpass.backend.service.TestGroupService;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfEnvironmentVariable;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.jdbc.core.JdbcTemplate;

import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;

import static org.junit.jupiter.api.Assertions.*;

@SpringBootTest(webEnvironment=SpringBootTest.WebEnvironment.RANDOM_PORT, properties={
        "spring.jpa.defer-datasource-initialization=true","spring.sql.init.mode=always",
        "spring.sql.init.schema-locations=classpath:exam-editor-legacy.sql",
        "spring.jpa.show-sql=false"})
@EnabledIfEnvironmentVariable(named="EXAM_TEST_DATABASE_URL", matches="jdbc:postgresql:.+")
class ExamEditorPostgresTest extends PostgresIntegrationTest {
    @org.junit.jupiter.api.io.TempDir static java.nio.file.Path sourceDirectory;
    @org.springframework.test.context.DynamicPropertySource
    static void uploadDirectory(org.springframework.test.context.DynamicPropertyRegistry properties) {
        properties.add("app.upload.source-dir", () -> sourceDirectory.toString());
    }
    @Autowired com.youpass.backend.service.upload.ExamSourceFiles sourceFiles;
    @LocalServerPort int port;
    @Autowired ObjectMapper json;
    @Autowired JwtService jwt;
    @Autowired JdbcTemplate db;
    @Autowired ExamSchemaMigration migration;
    @Autowired com.youpass.backend.service.upload.ExamSources sources;
    @Autowired TestGroupService catalogue;
    @Autowired ExamEditorValidation editorValidation;

    private HttpResponse<String> request(String path, String role, String body) throws Exception {
        var builder = HttpRequest.newBuilder(URI.create("http://127.0.0.1:" + port + "/api/admin/" + path));
        if (role != null) builder.header("Authorization","Bearer " + jwt.generateToken(901L,"exam@example.invalid",role));
        if (body != null) builder.header("Content-Type","application/json").POST(HttpRequest.BodyPublishers.ofString(body));
        return HttpClient.newHttpClient().send(builder.build(),HttpResponse.BodyHandlers.ofString());
    }

    private JsonNode ok(String path, String body) throws Exception {
        var res = request(path,"ADMIN",body);
        assertEquals(200,res.statusCode(),res.body());
        return json.readTree(res.body());
    }

    @Test void migratesCompleteAndIncompleteGroupsAndPreservesSubmissions() throws Exception {
        migration.afterSingletonsInstantiated();
        var group = ok("reading/exams/GROUP/100",null);
        assertEquals(1,group.path("revision").asInt());
        assertEquals("PUBLISHED",group.path("status").asText());
        assertTrue(group.path("issues").isEmpty());
        assertEquals(3,group.at("/content/passages").size());
        var first = group.at("/content/passages/0/questionGroups/0");
        assertEquals("image.png",first.path("imageUrl").asText());
        assertEquals("Quotation",first.at("/questions/0/answer/quoteInPassage").asText());
        assertEquals(1001,first.at("/questions/0/id").asLong());
        assertEquals("DRAFT",ok("reading/exams/GROUP/200",null).path("status").asText());
        assertEquals(java.util.List.of(100L),catalogue.getAllReadingFullTest().stream().map(x -> x.getId()).toList());
        assertTrue(catalogue.getAllListeningFullTest().isEmpty());
        assertEquals(1,db.queryForObject("""
                select count(*) from submissions s join reading_questions q on q.passage_id=s.reference_id
                where s.id=902 and s.score=1 and s.answer_data::jsonb->>q.id::text='tree'
                """,Integer.class));
        var legacy = ok("listening/exams/SINGLE/101",null);
        assertEquals("Legacy question",legacy.at("/content/tracks/0/questionGroups/0/questions/0/questionText").asText());
        assertTrue(legacy.path("issues").toString().contains("content.tracks[0].questionGroups[0].questions[0].questionNumber"));
    }

    @Test void sourceFollowsConfirmedDraftThroughPublication() throws Exception {
        String task = java.util.UUID.randomUUID().toString();
        sourceFiles.save(task, "source".getBytes(java.nio.charset.StandardCharsets.UTF_8));
        // Completed V12 preview, with no sourceTaskId embedded in its JSON.
        db.update("insert into reading_upload_tasks(id,status) values (?,'COMPLETED')",task);
        db.update("""
                insert into exam_upload_inputs(task_id,skill,owner_name,filename,source_hash,finished)
                values (?,'READING','admin','example.docx',sha256('source'::bytea),true)
                """,task);
        String draft = """
                {"sourceTaskId":"%s","passages":[{"title":"Source test","content":"Sample","orderIndex":1,
                 "questionGroups":[{"groupType":"SHORT_ANSWER","orderIndex":1,"questions":[{"questionNumber":1,
                 "questionType":"SHORT_ANSWER","questionText":"Question","answer":{"answerKey":"sample"}}]}]}]}
                """.formatted(task);
        long id = ok("reading/confirm-save",draft).at("/passageIds/0").asLong();
        assertEquals(409,request("reading/confirm-save","ADMIN",draft).statusCode());
        String path = "reading/exams/SINGLE/" + id;
        assertTrue(ok(path + "/sources?revision=1",null).at("/0/expiresAt").isNull());
        assertEquals(403,request("reading/tasks/" + task + "/source","USER",null).statusCode());
        var download = request("reading/tasks/" + task + "/source","ADMIN",null);
        assertEquals(200,download.statusCode());
        assertEquals("source",download.body());
        var published = ok(path + "/publish?expectedRevision=1","");
        assertEquals("PUBLISHED",published.path("status").asText());
        var source = ok(path + "/sources?revision=" + published.path("revision").asLong(),null).get(0);
        assertEquals(task,source.path("taskId").asText());
        assertTrue(source.path("expiresAt").isTextual());
        assertTrue(source.path("available").asBoolean());
    }

    @Test void groupSourceWaitsForFullTestEvenAfterStandalonePartIsPublished() throws Exception {
        var group = ok("reading/exams/GROUP/100",null);
        long item = group.at("/content/passages/0/id").asLong();
        var task = java.util.UUID.randomUUID().toString();
        db.update("insert into reading_upload_tasks(id,status) values (?,'COMPLETED')",task);
        db.update("""
                insert into exam_upload_inputs(task_id,skill,owner_name,filename,source_hash,finished)
                values (?,'READING','admin','full.docx',sha256('docx'::bytea),true)
                """,task);
        sources.link("reading",task,100L,java.util.List.of(item));
        sources.published("reading",item);
        assertTrue(ok("reading/exams/GROUP/100/sources?revision=1",null).get(0).path("expiresAt").isNull());
        sources.groupPublished(100L);
        var result = ok("reading/exams/GROUP/100/sources?revision=1",null).get(0);
        assertEquals(task,result.path("taskId").asText());
        assertTrue(result.path("expiresAt").isTextual());
    }

    @Test void enforcesAdminAndSkillScope() throws Exception {
        assertEquals(401,request("reading/exams/GROUP/100",null,null).statusCode());
        assertEquals(403,request("reading/exams/GROUP/100","USER",null).statusCode());
        assertEquals(404,request("listening/exams/GROUP/100","ADMIN",null).statusCode());
        assertEquals(400,request("reading/exams/INVALID/100","ADMIN",null).statusCode());
    }

    @Test void checksListeningPartCountQuestionSequenceAndContentBeforePublication() {
        var tree = json.createObjectNode().put("examTitle", "Listening");
        var tracks = tree.putArray("tracks");
        for (int part = 0; part < 4; part++) {
            var track = tracks.addObject().put("orderIndex", part + 1).put("title", "Part " + (part + 1))
                    .put("audioUrl", "part.mp3");
            var questions = track.putArray("questionGroups").addObject().put("orderIndex", 1)
                    .put("groupType", "SHORT_ANSWER").putArray("questions");
            for (int q = 1; q <= 10; q++) {
                questions.addObject().put("questionNumber", part * 10 + q).put("questionType", "SHORT_ANSWER")
                        .put("questionText", "Question").putObject("answer").put("answerKey", "Key");
            }
        }
        assertTrue(editorValidation.validate("listening", true, tree).isEmpty());
        var last = (com.fasterxml.jackson.databind.node.ObjectNode) tree.at("/tracks/3/questionGroups/0/questions/9");
        last.put("questionNumber", 41).remove("answer");
        var issues = editorValidation.validate("listening", true, tree);
        assertTrue(issues.stream().anyMatch(i -> i.getCode().equals("FULL_NUMBER_SEQUENCE")));
        assertTrue(issues.stream().anyMatch(i -> i.getCode().equals("ANSWER_MISSING")));
        tracks.remove(3);
        assertTrue(editorValidation.validate("listening", true, tree).stream()
                .anyMatch(i -> i.getCode().equals("FULL_PART_COUNT")));
    }

    @Test void savesIndependentReadingAndCompleteListeningTree() throws Exception {
        var reading = ok("reading/confirm-save","""
                {"passages":[{"title":"Standalone","content":"Passage","questionGroups":[{"groupType":"SHORT_ANSWER",
                "questions":[{"questionNumber":1,"questionType":"SHORT_ANSWER","questionText":"Q",
                "answer":{"answerKey":" Key ","transcriptReference":"reference","paragraphReference":"P2"}}]}]}]}
                """);
        assertTrue(reading.path("testGroupId").isNull());
        var passage = ok("reading/exams/SINGLE/" + reading.at("/passageIds/0").asLong(),null);
        assertTrue(passage.path("examGroupId").isNull());
        assertEquals("reference",passage.at("/content/passages/0/questionGroups/0/questions/0/answer/transcriptReference").asText());
        var saved = ok("listening/confirm-save","""
                {"targetTestGroupId":300,"tracks":[{"title":"New track","orderIndex":2,"audioUrl":"new.mp3","transcript":"Audio text",
                "questionGroups":[{"orderIndex":1,"groupType":"MAP_PLAN_LABELLING","instruction":"Label the map",
                "sharedContent":"Map notes","imageUrl":"map.png","questions":[{"questionNumber":2,
                "questionType":"MAP_PLAN_LABELLING","questionText":"Where?","answer":{"answerKey":" North ",
                "explanation":"On the map","quoteInTranscript":"Go north"}}]}]}]}
                """);
        var track = ok("listening/exams/SINGLE/" + saved.at("/trackIds/0").asLong(),null).at("/content/tracks/0");
        assertEquals("Audio text",track.path("transcript").asText());
        var group = track.at("/questionGroups/0");
        assertEquals("Label the map",group.path("instruction").asText());
        assertEquals("map.png",group.path("imageUrl").asText());
        assertEquals("Map notes",group.path("sharedContent").asText());
        assertTrue(group.path("id").asLong()>0);
        var answer = group.at("/questions/0/answer");
        assertEquals("north",answer.path("normalizedAnswer").asText());
        assertEquals("On the map",answer.path("explanation").asText());
        assertEquals("Go north",answer.path("quoteInTranscript").asText());
        assertTrue(answer.path("id").asLong()>0);
        var full = ok("listening/exams/GROUP/300",null);
        assertEquals(2,full.path("revision").asInt());
        assertEquals(track,full.at("/content/tracks/1"));
        assertEquals(1,db.queryForObject("""
                select count(*) from exam_group_version_items i join exam_group_versions v on i.version_id=v.id
                where v.group_id=300 and v.revision=1
                """,Integer.class));
    }
}
