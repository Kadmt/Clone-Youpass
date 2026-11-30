package com.youpass.backend.service.exam;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ObjectNode;
import com.youpass.backend.PostgresIntegrationTest;
import com.youpass.backend.security.JwtService;
import com.youpass.backend.service.writing.WritingAiService;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfEnvironmentVariable;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.bean.override.mockito.MockitoBean;

import java.net.URI;
import java.net.http.*;
import java.util.concurrent.TimeUnit;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.timeout;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@SpringBootTest(webEnvironment=SpringBootTest.WebEnvironment.RANDOM_PORT,properties={
        "spring.jpa.defer-datasource-initialization=true","spring.sql.init.mode=always",
        "spring.sql.init.schema-locations=classpath:exam-editor-legacy.sql",
        "spring.jpa.show-sql=false","app.exams.published-corrections-enabled=true"})
@EnabledIfEnvironmentVariable(named="EXAM_TEST_DATABASE_URL",matches="jdbc:postgresql:.+")
class ExamAttemptPostgresTest extends PostgresIntegrationTest {
    @Autowired ObjectMapper json;
    @Autowired JwtService jwt;
    @Autowired JdbcTemplate db;
    @Autowired ExamSnapshots snapshots;
    @MockitoBean WritingAiService writingAi;
    @LocalServerPort int port;
    final HttpClient http = HttpClient.newHttpClient();

    HttpRequest request(String method,String path,JsonNode body,String role,long userId) {
        return HttpRequest.newBuilder(URI.create("http://127.0.0.1:"+port+"/api/"+path))
                .header("Authorization","Bearer "+jwt.generateToken(userId,"test@example.invalid",role))
                .header("Content-Type","application/json")
                .method(method,body == null ? HttpRequest.BodyPublishers.noBody() : HttpRequest.BodyPublishers.ofString(body.toString())).build();
    }

    JsonNode call(String method,String path,JsonNode body,String role,int status) throws Exception {
        var response = http.send(request(method,path,body,role,901),HttpResponse.BodyHandlers.ofString());
        assertEquals(status,response.statusCode(),response.body());
        return response.body().isBlank() ? json.nullNode() : json.readTree(response.body());
    }

    ObjectNode patch(JsonNode editor) {
        var request = json.createObjectNode().put("expectedRevision",editor.path("revision").asLong())
                .put("correctionReason","Incorrect question");
        request.set("content",editor.path("content").deepCopy());
        return request;
    }

    String newSingle(String skill) throws Exception {
        var upload = json.createObjectNode();
        var item = upload.putArray(skill.equals("reading") ? "passages" : "tracks").addObject()
                .put("title","Original").put("orderIndex",1);
        if (skill.equals("reading")) item.put("content","Passage");
        else item.put("audioUrl","audio.mp3").put("transcript","The answer is tree.");
        item.putArray("questionGroups").addObject().put("groupType","SHORT_ANSWER").put("orderIndex",1)
                .putArray("questions").addObject().put("questionType","SHORT_ANSWER").put("questionText","What?")
                .put("questionNumber",1).putObject("answer").put("answerKey","tree").put("explanation","Because");
        var saved = call("POST","admin/"+skill+"/confirm-save",upload,"ADMIN",200);
        long id = saved.at(skill.equals("reading") ? "/passageIds/0" : "/trackIds/0").asLong();
        call("POST","admin/"+skill+"/exams/SINGLE/"+id+"/publish?expectedRevision=1",null,"ADMIN",200);
        return Long.toString(id);
    }

    String startPath(String skill,String id) { return skill+"/auth/"+(skill.equals("reading") ? "passages/" : "tracks/")+id+"/attempts"; }
    String attempt(JsonNode progress) { return "exams/auth/attempts/"+progress.path("attemptId").asLong(); }
    JsonNode firstQuestion(JsonNode attempt) { return attempt.at("/items/0/content/questionGroups/0/questions/0"); }
    ObjectNode answers(long question,String value) {
        ObjectNode body = json.createObjectNode();
        body.putObject("answers").put(Long.toString(question),value);
        return body;
    }

    @ParameterizedTest @ValueSource(strings={"reading","listening"})
    void correctsTitleThenContentPreservingHistoryAndDraft(String skill) throws Exception {
        String id = newSingle(skill);
        String editor = "admin/"+skill+"/exams/SINGLE/"+id;
        String field = skill.equals("reading") ? "passages" : "tracks";
        var old = call("POST",startPath(skill,id),null,"USER",200);
        long q = firstQuestion(old).path("id").asLong();
        assertTrue(firstQuestion(old).path("answer").isMissingNode());
        assertTrue(old.at("/items/0/content/transcript").isMissingNode());
        var pending = call("POST",startPath(skill,id),null,"USER",200);
        var draft = answers(q,"my draft").put("expectedRevision",0);
        assertEquals(1,call("PUT",attempt(pending)+"/answers",draft,"USER",200).path("draftRevision").asInt());
        assertEquals("DRAFT_REVISION_CONFLICT",call("PUT",attempt(pending)+"/answers",draft,"USER",409).path("code").asText());
        var forbidden = http.send(request("GET",attempt(pending),null,"USER",902),HttpResponse.BodyHandlers.ofString());
        assertEquals(404,forbidden.statusCode());
        var scored = call("POST",attempt(old)+"/submit",answers(q,"tree"),"USER",200);
        assertEquals(1,scored.path("score").asInt());
        var rename = patch(call("GET",editor,null,"ADMIN",200));
        ((ObjectNode)rename.path("content")).put("examTitle","New title");
        ((ObjectNode)rename.at("/content/"+field+"/0")).put("title","New title");
        var renamed = call("PUT",editor,rename,"ADMIN",200);
        assertEquals(0,renamed.path("cancelledAttempts").asInt(-1));
        assertEquals("IN_PROGRESS",call("GET",attempt(pending),null,"USER",200).path("status").asText());

        var change = patch(renamed);
        ((ObjectNode)change.at("/content/"+field+"/0/questionGroups/0/questions/0/answer")).put("answerKey","rock");
        assertEquals(1,call("PUT",editor,change,"ADMIN",200).path("cancelledAttempts").asInt());
        var cancelled = call("GET",attempt(pending),null,"USER",200);
        assertEquals("CANCELLED_BY_CORRECTION",cancelled.path("status").asText());
        assertTrue(cancelled.path("restartAvailable").asBoolean());
        assertEquals("Incorrect question",cancelled.path("reason").asText());
        assertEquals("my draft",cancelled.path("answers").path(Long.toString(q)).asText());
        assertEquals("ATTEMPT_CANCELLED",call("POST",attempt(pending)+"/submit",answers(q,"tree"),"USER",409).path("code").asText());
        String legacySubmit = skill+"/auth/"+(skill.equals("reading") ? "passage/" : "tracks/")+id+"/submit";
        assertEquals("ATTEMPT_REQUIRED",call("POST",legacySubmit,answers(q,"tree"),"USER",409).path("code").asText());
        assertEquals("ATTEMPT_CANCELLED",call("POST",legacySubmit+"?attemptId="+pending.path("attemptId").asLong(),
                answers(q,"tree"),"USER",409).path("code").asText());
        assertEquals(scored.path("submissionId"),call("POST",attempt(old)+"/submit",answers(q,"rock"),"USER",200).path("submissionId"));
        var review = call("GET","exams/auth/submissions/"+scored.path("submissionId").asLong(),null,"USER",200);
        assertEquals("tree",firstQuestion(review).path("answer").path("answerKey").asText());
        var restarted = call("POST",startPath(skill,id),null,"USER",200);
        assertNotEquals(q,firstQuestion(restarted).path("id").asLong());
        assertEquals(400,http.send(request("POST",attempt(restarted)+"/submit",answers(q,"tree"),"USER",901),
                HttpResponse.BodyHandlers.ofString()).statusCode());
    }

    @Test void groupAndSubmitRaceKeepsCorrectOutcomeAndUnrelatedSingle() throws Exception {
        var full = call("POST","exams/auth/groups/100/attempts",null,"USER",200);
        assertEquals(3,full.path("items").size());
        var unrelated = call("POST",startPath("reading","102"),null,"USER",200);
        String editor = "admin/reading/exams/SINGLE/101";
        var change = patch(call("GET",editor,null,"ADMIN",200));
        ((ObjectNode)change.at("/content/passages/0/questionGroups/0/questions/0")).put("questionText","Corrected");
        var a = http.sendAsync(request("PUT",editor,change,"ADMIN",901),HttpResponse.BodyHandlers.ofString());
        var b = http.sendAsync(request("POST",attempt(full)+"/submit",
                answers(firstQuestion(full).path("id").asLong(),"tree"),"USER",901),HttpResponse.BodyHandlers.ofString());
        var correction = a.get(15,TimeUnit.SECONDS);
        var submit = b.get(15,TimeUnit.SECONDS);
        assertEquals(200,correction.statusCode(),correction.body());
        var finalState = call("GET",attempt(full),null,"USER",200);
        int cancelled = json.readTree(correction.body()).path("cancelledAttempts").asInt(-1);
        if (submit.statusCode()==200) {
            assertEquals("SUBMITTED",finalState.path("status").asText());
            assertEquals(0,cancelled);
            assertEquals(40,json.readTree(submit.body()).path("totalQuestions").asInt());
        } else {
            assertEquals(409,submit.statusCode(),submit.body());
            assertEquals("CANCELLED_BY_CORRECTION",finalState.path("status").asText());
            assertEquals(1,cancelled);
        }
        assertEquals("IN_PROGRESS",call("GET",attempt(unrelated),null,"USER",200).path("status").asText());
        assertEquals("Corrected",firstQuestion(call("POST","exams/auth/groups/100/attempts",null,"USER",200)).path("questionText").asText());
    }

    @Test void concurrentStartAndDraftSaveObserveTheCorrection() throws Exception {
        String id = newSingle("reading");
        String start = startPath("reading",id);
        var old = call("POST",start,null,"USER",200);
        long questionId = firstQuestion(old).path("id").asLong();
        String editor = "admin/reading/exams/SINGLE/"+id;
        var change = patch(call("GET",editor,null,"ADMIN",200));
        ((ObjectNode)change.at("/content/passages/0/questionGroups/0/questions/0")).put("questionText","Revised");
        var correction = http.sendAsync(request("PUT",editor,change,"ADMIN",901),HttpResponse.BodyHandlers.ofString());
        var startRace = http.sendAsync(request("POST",start,null,"USER",901),HttpResponse.BodyHandlers.ofString());
        var save = http.sendAsync(request("PUT",attempt(old)+"/answers",answers(questionId,"draft").put("expectedRevision",0),
                "USER",901),HttpResponse.BodyHandlers.ofString());
        var correctionResponse = correction.get(15,TimeUnit.SECONDS);
        assertEquals(200,correctionResponse.statusCode(),correctionResponse.body());
        var started = startRace.get(15,TimeUnit.SECONDS);
        assertEquals(200,started.statusCode(),started.body());
        var concurrent = json.readTree(started.body());
        var concurrentStatus = call("GET",attempt(concurrent),null,"USER",200);
        boolean tookOldVersion = firstQuestion(concurrent).path("id").asLong() == questionId;
        assertEquals(tookOldVersion ? "CANCELLED_BY_CORRECTION" : "IN_PROGRESS",concurrentStatus.path("status").asText());
        assertEquals(tookOldVersion ? 2 : 1,json.readTree(correctionResponse.body()).path("cancelledAttempts").asInt());

        var draftSave = save.get(15,TimeUnit.SECONDS);
        var oldStatus = call("GET",attempt(old),null,"USER",200);
        assertEquals("CANCELLED_BY_CORRECTION",oldStatus.path("status").asText());
        if (draftSave.statusCode()==200) {
            assertEquals("draft",oldStatus.path("answers").path(Long.toString(questionId)).asText());
        } else {
            assertEquals(409,draftSave.statusCode(),draftSave.body());
            assertEquals("ATTEMPT_CANCELLED",json.readTree(draftSave.body()).path("code").asText());
            assertTrue(oldStatus.path("answers").isEmpty());
        }
    }

    @Test void replacingPublishedPartCancelsItsSingleAndFullButNotOtherSingles() throws Exception {
        long groupId = db.queryForObject("insert into test_groups(title,skill_type) values ('Group','reading') returning id",Long.class);
        snapshots.captureGroup(groupId,false);
        String path = "admin/reading/exams/GROUP/"+groupId;
        var request = patch(call("GET",path,null,"ADMIN",200));
        var parts = ((ObjectNode)request.path("content")).putArray("passages");
        for (var existing : call("GET","admin/reading/exams/GROUP/100",null,"ADMIN",200).at("/content/passages")) {
            JsonNode duplicate = existing.deepCopy();
            stripIds(duplicate);
            parts.add(duplicate);
        }
        var draft = call("PUT",path,request,"ADMIN",200);
        var published = call("POST",path+"/publish?expectedRevision="+draft.path("revision").asLong(),null,"ADMIN",200);
        assertEquals("PUBLISHED",published.path("status").asText());
        long firstId = published.at("/content/passages/0/id").asLong();
        long secondId = published.at("/content/passages/1/id").asLong();
        var first = call("POST",startPath("reading",Long.toString(firstId)),null,"USER",200);
        var second = call("POST",startPath("reading",Long.toString(secondId)),null,"USER",200);
        var full = call("POST","exams/auth/groups/"+groupId+"/attempts",null,"USER",200);
        var replace = patch(published);
        var revisedParts = (com.fasterxml.jackson.databind.node.ArrayNode)replace.at("/content/passages");
        stripIds(revisedParts.get(1));
        var result = call("PUT",path,replace,"ADMIN",200);
        assertEquals(2,result.path("cancelledAttempts").asInt());
        assertEquals("IN_PROGRESS",call("GET",attempt(first),null,"USER",200).path("status").asText());
        var retired = call("GET",attempt(second),null,"USER",200);
        assertEquals("CANCELLED_BY_CORRECTION",retired.path("status").asText());
        assertFalse(retired.path("restartAvailable").asBoolean());
        assertTrue(call("GET",attempt(full),null,"USER",200).path("restartAvailable").asBoolean());
        call("POST",startPath("reading",Long.toString(secondId)),null,"USER",404);
    }

    @ParameterizedTest @ValueSource(strings={"reading","listening"})
    void adminRetiresAnIndependentExamAndPreservesItsSubmittedReview(String skill) throws Exception {
        String id = newSingle(skill);
        String path = "admin/"+skill+"/exams/SINGLE/"+id;
        var open = call("POST",startPath(skill,id),null,"USER",200);
        var submitted = call("POST",startPath(skill,id),null,"USER",200);
        long questionId = firstQuestion(submitted).path("id").asLong();
        var scored = call("POST",attempt(submitted)+"/submit",answers(questionId,"tree"),"USER",200);
        var request = json.createObjectNode().put("expectedRevision",2).put("correctionReason","No longer offered");
        call("DELETE",path,request,"USER",403);
        call("DELETE",path,request,"ADMIN",409);
        request.put("expectedRevision",1);
        var retired = call("DELETE",path,request,"ADMIN",200);
        assertEquals("RETIRED",retired.path("status").asText());
        assertEquals(2,retired.path("revision").asInt());
        assertEquals(1,retired.path("cancelledAttempts").asInt());
        assertEquals(0,call("DELETE",path,request,"ADMIN",200).path("cancelledAttempts").asInt());
        assertEquals("RETIRED",call("GET",path,null,"ADMIN",200).path("status").asText());
        call("POST",startPath(skill,id),null,"USER",404);
        assertFalse(call("GET",attempt(open),null,"USER",200).path("restartAvailable").asBoolean());
        var review = call("GET","exams/auth/submissions/"+scored.path("submissionId").asLong(),null,"USER",200);
        assertEquals(1,review.path("result").path("score").asInt());
        assertEquals("tree",firstQuestion(review).path("answer").path("answerKey").asText());
        assertEquals(1,db.queryForObject("""
                select count(*) from exam_corrections where skill=? and scope='SINGLE' and resource_id=?
                and action='RETIRE' and reason='No longer offered'
                """,Integer.class,skill,Long.parseLong(id)));
    }

    @Test void retiringGroupAlsoRetiresItsPartsAndPreventsFurtherEdits() throws Exception {
        long groupId = db.queryForObject("insert into test_groups(title,skill_type) values ('Retire group','reading') returning id",Long.class);
        snapshots.captureGroup(groupId,false);
        String path = "admin/reading/exams/GROUP/"+groupId;
        var create = patch(call("GET",path,null,"ADMIN",200));
        var parts = ((ObjectNode)create.path("content")).putArray("passages");
        for (var existing : call("GET","admin/reading/exams/GROUP/100",null,"ADMIN",200).at("/content/passages")) {
            JsonNode duplicate = existing.deepCopy();
            stripIds(duplicate);
            parts.add(duplicate);
        }
        var draft = call("PUT",path,create,"ADMIN",200);
        var published = call("POST",path+"/publish?expectedRevision="+draft.path("revision").asLong(),null,"ADMIN",200);
        long partId = published.at("/content/passages/0/id").asLong();
        String partPath = "admin/reading/exams/SINGLE/"+partId;
        var request = json.createObjectNode().put("expectedRevision",1).put("correctionReason","Withdraw full exam");
        call("DELETE",partPath,request,"ADMIN",409);

        var full = call("POST","exams/auth/groups/"+groupId+"/attempts",null,"USER",200);
        var single = call("POST",startPath("reading",Long.toString(partId)),null,"USER",200);
        request.put("expectedRevision",published.path("revision").asLong());
        var retired = call("DELETE",path,request,"ADMIN",200);
        assertEquals(2,retired.path("cancelledAttempts").asInt());
        assertEquals("RETIRED",call("GET",partPath,null,"ADMIN",200).path("status").asText());
        for (var progress : java.util.List.of(full,single)) {
            var cancelled = call("GET",attempt(progress),null,"USER",200);
            assertEquals("CANCELLED_BY_CORRECTION",cancelled.path("status").asText());
            assertFalse(cancelled.path("restartAvailable").asBoolean());
        }
        call("POST","exams/auth/groups/"+groupId+"/attempts",null,"USER",404);
        call("PUT",path,patch(published),"ADMIN",409);
        call("POST",path+"/publish?expectedRevision="+retired.path("revision").asLong(),null,"ADMIN",409);
        var upload = json.createObjectNode().put("targetTestGroupId",groupId);
        upload.set("passages",parts);
        call("POST","admin/reading/confirm-save",upload,"ADMIN",409);
    }

    @Test void retiredWritingPromptStopsNewSubmissionsButPreservesAcceptedWork() throws Exception {
        String essay = "This is an essay long enough for server validation.";
        when(writingAi.evaluateWriting(any(),eq(essay))).thenThrow(new IllegalStateException("Test grader"));
        long promptId = db.queryForObject("""
                insert into writing_prompts(title,content,task_number) values ('Writing prompt','Explain the change.','TASK2')
                returning id
                """,Long.class);
        String path = "writing/auth/prompts/"+promptId;
        var body = json.createObjectNode().put("answer",essay);
        var submitted = call("POST",path+"/submit",body,"USER",202);
        var request = json.createObjectNode().put("correctionReason","Retired prompt");
        String admin = "admin/writing/prompts/"+promptId;
        call("DELETE",admin,request,"USER",403);
        assertEquals("RETIRED",call("DELETE",admin,request,"ADMIN",200).path("status").asText());
        var retry = json.createObjectNode().put("correctionReason","Second reason");
        call("DELETE",admin,retry,"ADMIN",200);
        call("GET",path,null,"USER",404);
        call("POST",path+"/submit",body,"USER",404);
        var catalogue = call("GET","writing/public/prompts",null,"USER",200);
        for (var item : catalogue) assertNotEquals(promptId,item.path("id").asLong());
        verify(writingAi,timeout(5000)).evaluateWriting(any(),eq(essay));
        var review = call("GET","writing/auth/submissions/"+submitted.path("submissionId").asLong(),null,"USER",200);
        assertEquals(essay,review.path("essay").asText());
        assertEquals("Writing prompt",review.path("promptTitle").asText());
        assertEquals("Retired prompt",db.queryForObject("select retirement_reason from writing_prompts where id=?",String.class,promptId));
    }

    private void stripIds(JsonNode node) {
        if (node instanceof ObjectNode object) object.remove("id");
        node.forEach(this::stripIds);
    }
}
