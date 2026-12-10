package com.youpass.backend.service.exam;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ObjectNode;
import com.youpass.backend.PostgresIntegrationTest;
import com.youpass.backend.security.JwtService;
import com.youpass.backend.service.writing.WritingAiService;
import com.youpass.backend.service.vocabulary.VocabularyTutor;
import com.youpass.backend.service.vocabulary.EnglishDictionary;
import com.youpass.backend.service.vocabulary.DictionaryTranslator;
import java.util.List;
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
    @MockitoBean VocabularyTutor tutor;
    @MockitoBean EnglishDictionary dictionary;
    @MockitoBean DictionaryTranslator translator;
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

    @Test void submissionHistoryPaginatesWithinLearnerAndSkill() throws Exception {
        long learner = 9860;
        db.update("insert into users(id,email,user_name,password_hash,created_at) values (?,?,?,?,now())",
                learner,"history@example.invalid","History","unused");
        String reading = "submissions?skillType=reading";
        var empty = history(learner,reading);
        assertEquals(0,json.readTree(empty.body()).size());
        assertTrue(empty.headers().firstValue("X-Next-Cursor").isEmpty());

        db.update("""
                insert into submissions(user_id,reference_id,skill_type,score,created_at,status)
                select ?,101,'reading',0,timestamp '2026-01-01','COMPLETED' from generate_series(1,20)
                """,learner);
        var exactly = history(learner,reading);
        var twenty = json.readTree(exactly.body());
        assertEquals(20,twenty.size());
        assertTrue(exactly.headers().firstValue("X-Next-Cursor").isEmpty());
        db.update("""
                insert into submissions(user_id,reference_id,skill_type,created_at,status)
                values (?,101,'reading',timestamp '2026-01-01','COMPLETED'),(?,101,'writing',now(),'PROCESSING')
                """,learner,learner);
        var first = history(learner,reading);
        var rows = json.readTree(first.body());
        assertEquals(20,rows.size());
        assertEquals(twenty.get(0).get("id"),rows.get(1).get("id"));
        assertFalse(rows.get(0).get("title").asText().isBlank());
        String cursor = first.headers().firstValue("X-Next-Cursor").orElseThrow();
        assertEquals(rows.get(19).get("id").asText(),cursor);
        db.update("insert into submissions(user_id,reference_id,skill_type,created_at,status) values (?,101,'reading',now(),'COMPLETED')",learner);
        var next = history(learner,reading+"&cursor="+cursor);
        assertEquals(json.createArrayNode().add(twenty.get(19)),json.readTree(next.body()));
        assertTrue(next.headers().firstValue("X-Next-Cursor").isEmpty());
        assertEquals(0,json.readTree(history(901,reading+"&cursor="+cursor).body()).size());
        assertEquals(0,json.readTree(history(learner,"listening/auth/submissions?cursor="+cursor).body()).size());
        var writing = json.readTree(history(learner,"writing/auth/submissions").body());
        assertEquals(1,writing.size());
        assertEquals("PROCESSING",writing.get(0).get("status").asText());
        assertEquals(20,json.readTree(history(learner,"submissions").body()).size());
    }

    private HttpResponse<String> history(long user,String path) throws Exception {
        var response = http.send(request("GET",path,null,"USER",user),HttpResponse.BodyHandlers.ofString());
        assertEquals(200,response.statusCode(),response.body());
        return response;
    }

    ObjectNode patch(JsonNode editor) {
        var request = json.createObjectNode().put("expectedRevision",editor.path("revision").asLong())
                .put("correctionReason","Incorrect question");
        request.set("content",editor.path("content").deepCopy());
        return request;
    }

    String newSingle(String skill) throws Exception {
        return newSingle(skill,"tree");
    }

    String newSingle(String skill,String answerKey) throws Exception {
        var upload = json.createObjectNode();
        var item = upload.putArray(skill.equals("reading") ? "passages" : "tracks").addObject()
                .put("title","Original").put("orderIndex",1);
        if (skill.equals("reading")) item.put("content","Firms bear the cost.");
        else item.put("audioUrl","audio.mp3").put("transcript","The answer is tree.");
        item.putArray("questionGroups").addObject().put("groupType","SHORT_ANSWER").put("orderIndex",1)
                .putArray("questions").addObject().put("questionType","SHORT_ANSWER").put("questionText","What?")
                .put("questionNumber",1).putObject("answer").put("answerKey",answerKey).put("explanation","Because");
        var saved = call("POST","admin/"+skill+"/confirm-save",upload,"ADMIN",200);
        long id = saved.at(skill.equals("reading") ? "/passageIds/0" : "/trackIds/0").asLong();
        call("POST","admin/"+skill+"/exams/SINGLE/"+id+"/publish?expectedRevision=1",null,"ADMIN",200);
        return Long.toString(id);
    }

    String startPath(String skill,String id) { return skill+"/auth/"+(skill.equals("reading") ? "passages/" : "tracks/")+id+"/attempts"; }

    @ParameterizedTest @ValueSource(strings={"reading","listening"})
    void onlyOneTabCanReplaceTheConfirmedDraft(String skill) throws Exception {
        String start = startPath(skill,newSingle(skill));
        var original = call("POST",start,null,"USER",200);
        var draft = answers(firstQuestion(original).get("id").asLong(),"a draft").put("expectedRevision",0);
        var saved = call("PUT",attempt(original)+"/answers",draft,"USER",200);
        assertSameProgress(saved,call("POST",start,null,"USER",200));

        String replace = start+"?replaceAttemptId="+original.get("attemptId").asLong();
        var first = http.sendAsync(request("POST",replace,null,"USER",901),HttpResponse.BodyHandlers.ofString());
        var second = http.sendAsync(request("POST",replace,null,"USER",901),HttpResponse.BodyHandlers.ofString());
        var a = first.get(15,TimeUnit.SECONDS);
        var b = second.get(15,TimeUnit.SECONDS);
        var success = a.statusCode()==200 ? a : b;
        var conflict = a.statusCode()==200 ? b : a;
        assertEquals(200,success.statusCode(),success.body());
        assertEquals(409,conflict.statusCode(),conflict.body());
        assertEquals("DRAFT_CHANGED",json.readTree(conflict.body()).get("code").asText());
        var fresh = json.readTree(success.body());
        assertNotEquals(original.get("attemptId"),fresh.get("attemptId"));
        assertTrue(fresh.get("answers").isEmpty());
        call("GET",attempt(original),null,"USER",404);
        call("PUT",attempt(original)+"/answers",draft,"USER",404);
        call("POST",attempt(original)+"/submit",draft,"USER",404);
        assertSameProgress(fresh,call("POST",start,null,"USER",200));
    }

    @Test void fullReplacementDeletesLegacyDraftsOnlyForThatLearnerAndScope() throws Exception {
        String start = "exams/auth/groups/100/attempts";
        var original = call("POST",start,null,"USER",200);
        long originalId = original.get("attemptId").asLong();
        long historical = db.queryForObject("""
                insert into exam_attempts(user_id,skill,scope,group_id,group_version_id,resource_id,title,started_at)
                select user_id,skill,scope,group_id,group_version_id,resource_id,title,started_at-interval '1 day'
                from exam_attempts where id=? returning id
                """, Long.class, originalId);
        var single = call("POST",startPath("reading","101"),null,"USER",200);
        assertEquals(409,http.send(request("POST",start+"?replaceAttemptId="+originalId,null,"USER",902),
                HttpResponse.BodyHandlers.discarding()).statusCode());
        call("POST",start+"?replaceAttemptId="+historical,null,"USER",409);
        var fresh = call("POST",start+"?replaceAttemptId="+originalId,null,"USER",200);
        assertEquals(3,fresh.get("items").size());
        call("GET","exams/auth/attempts/"+historical,null,"USER",404);
        call("GET",attempt(original),null,"USER",404);
        assertSameProgress(single,call("GET",attempt(single),null,"USER",200));
        // Close the shared fixture so subsequent group-correction tests start independently.
        call("POST",attempt(fresh)+"/submit",answers(firstQuestion(fresh).get("id").asLong(),"x"),"USER",200);
        call("POST",attempt(single)+"/submit",answers(firstQuestion(single).get("id").asLong(),"x"),"USER",200);
    }

    @Test void listeningTimeLimitBelongsToPublishedVersion() throws Exception {
        var upload = json.createObjectNode().put("testTitle","Timed Listening").put("isSinglePart",false)
                .put("mockTimeLimitSeconds",2400);
        var tracks = upload.putArray("tracks");
        for (int part=0; part<4; part++) {
            var track = tracks.addObject().put("title","Part "+(part+1)).put("orderIndex",part+1)
                    .put("audioUrl","audio.mp3").put("transcript","Example transcript.");
            var questions = track.putArray("questionGroups").addObject().put("groupType","SHORT_ANSWER")
                    .put("orderIndex",1).putArray("questions");
            for (int i=1; i<=10; i++) questions.addObject().put("questionType","SHORT_ANSWER")
                    .put("questionNumber",part*10+i).put("questionText","What?").putObject("answer").put("answerKey","yes");
        }
        long group = call("POST","admin/listening/confirm-save",upload,"ADMIN",200).get("testGroupId").asLong();
        String editor = "admin/listening/exams/GROUP/"+group;
        var published = call("POST",editor+"/publish?expectedRevision=1",null,"ADMIN",200);
        assertEquals(2400,published.at("/content/mockTimeLimitSeconds").asInt());
        var options = json.createObjectNode().put("attemptMode","MOCK_EXAM");
        String start = "exams/auth/groups/"+group+"/attempts";
        var first = call("POST",start,options,"USER",200);
        var change = patch(published);
        ((ObjectNode)change.get("content")).put("mockTimeLimitSeconds",2100);
        var changed = call("PUT",editor,change,"ADMIN",200);
        assertEquals(0,changed.get("cancelledAttempts").asInt());
        assertEquals(2100,call("GET","listening/auth/test-groups/"+group+"/tracks",null,"USER",200)
                .get("mockTimeLimitSeconds").asInt());
        assertSameProgress(first,call("POST",start,null,"USER",200));
        var next = call("POST",start+"?replaceAttemptId="+first.get("attemptId"),options,"USER",200);
        assertEquals(2100,next.get("timeLimitSeconds").asInt());
        var clear = patch(changed);
        ((ObjectNode)clear.get("content")).putNull("mockTimeLimitSeconds");
        call("PUT",editor,clear,"ADMIN",200);
        call("POST",start+"?replaceAttemptId="+next.get("attemptId"),options,"USER",409);
        assertSameProgress(next,call("GET",attempt(next),null,"USER",200));
    }

    @Test void expiryWorkerClosesOfflineAttempt() throws Exception {
        var options = json.createObjectNode().put("timerMode","COUNT_DOWN").put("timeLimitSeconds",60);
        var p = call("POST",startPath("listening",newSingle("listening")),options,"USER",200);
        long id = p.get("attemptId").asLong();
        db.update("update exam_attempts set started_at=now()-interval '61 seconds',deadline_at=now()-interval '1 second' where id=?",id);
        org.awaitility.Awaitility.await().atMost(10,TimeUnit.SECONDS).until(() ->
                db.queryForObject("select count(*) from submissions where attempt_id=?",Integer.class,id)==1);
        var done = call("GET",attempt(p),null,"USER",200);
        assertEquals("SUBMITTED",done.get("status").asText());
    }

    @Test void countdownUsesLastSavedAnswersAndPersistsDeadlineResult() throws Exception {
        String path = startPath("reading",newSingle("reading"));
        var options = json.createObjectNode().put("timerMode","COUNT_DOWN").put("timeLimitSeconds",120);
        var progress = call("POST",path,options,"USER",200);
        assertEquals(120,progress.get("timeLimitSeconds").asInt());
        assertSameProgress(progress,call("POST",path,null,"USER",200));
        long q = firstQuestion(progress).get("id").asLong();
        call("PUT",attempt(progress)+"/answers",answers(q,"tree").put("expectedRevision",0),"USER",200);
        db.update("""
                update exam_attempts set started_at=now()-interval '121 seconds',deadline_at=now()-interval '1 second'
                where id=?
                """, progress.get("attemptId").asLong());
        var result = call("POST",attempt(progress)+"/submit",answers(q,"wrong"),"USER",200);
        assertEquals(1,result.get("score").asInt());
        assertEquals(120,result.get("durationSeconds").asInt());
        assertTrue(result.get("referenceBand").isNull());
        var review = call("GET","exams/auth/submissions/"+result.get("submissionId"),null,"USER",200);
        assertEquals("CORRECT",review.get("questionResults").get(Long.toString(q)).asText());
        assertEquals(result,review.get("result"));
        assertEquals("SUBMITTED",call("GET",attempt(progress),null,"USER",200).get("status").asText());
    }

    @Test void readingMockUsesServerLimitAndFullTestBand() throws Exception {
        var options = json.createObjectNode().put("attemptMode","MOCK_EXAM");
        String single = startPath("reading",newSingle("reading"));
        call("POST",single,options,"USER",400);
        var full = call("POST","exams/auth/groups/100/attempts",options,"USER",200);
        // Other tests may already have a practice draft for this fixture.
        if (!full.get("attemptMode").asText().equals("MOCK_EXAM"))
            full = call("POST","exams/auth/groups/100/attempts?replaceAttemptId="+full.get("attemptId"),options,"USER",200);
        assertEquals(3600,full.get("timeLimitSeconds").asInt());
        var blank = json.createObjectNode();
        blank.putObject("answers");
        var result = call("POST",attempt(full)+"/submit",blank,"USER",200);
        assertEquals(0.0,result.get("referenceBand").doubleValue());
        var review = call("GET","exams/auth/submissions/"+result.get("submissionId"),null,"USER",200);
        assertEquals(40,review.get("questionResults").size());
        review.get("questionResults").forEach(state -> assertEquals("BLANK",state.asText()));
        var firstTwo = new java.util.LinkedHashMap<Long,String>();
        for (var q : review.at("/items/0/content/questionGroups/0/questions")) {
            firstTwo.put(q.get("id").asLong(),q.at("/answer/answerKey").asText());
            var practice = call("POST","exams/auth/groups/100/attempts",null,"USER",200);
            var body = json.createObjectNode();
            body.set("answers",json.valueToTree(firstTwo));
            var marks = call("POST",attempt(practice)+"/submit",body,"USER",200);
            assertEquals((double)firstTwo.size(),marks.get("referenceBand").doubleValue());
            if (firstTwo.size()==2) break;
        }
        assertEquals(2,firstTwo.size());
    }

    @Test void readingAcceptsOnlyKeysPublishedForTheAttempt() throws Exception {
        String id = newSingle("reading","eighteen");
        String start = startPath("reading",id);
        var old = call("POST",start,null,"USER",200);
        var oldAnswers = answers(firstQuestion(old).get("id").asLong(),"18");
        var original = call("POST",attempt(old)+"/submit",oldAnswers,"USER",200);
        assertEquals(0,original.get("score").asInt());

        String editor = "admin/reading/exams/SINGLE/"+id;
        var change = patch(call("GET",editor,null,"ADMIN",200));
        var question = (ObjectNode) change.at("/content/passages/0/questionGroups/0/questions/0");
        question.putArray("alternativeAnswers").addObject().put("answerKey","18");
        call("PUT",editor,change,"ADMIN",200);

        for (String answer : List.of(" 18 "," EIGHTEEN ","19"," ")) {
            var current = call("POST",start,null,"USER",200);
            assertNotEquals(old.at("/items/0/versionId"),current.at("/items/0/versionId"));
            assertTrue(firstQuestion(current).path("alternativeAnswers").isMissingNode());
            var result = call("POST",attempt(current)+"/submit",
                    answers(firstQuestion(current).get("id").asLong(),answer),"USER",200);
            int expected = List.of(" 18 "," EIGHTEEN ").contains(answer) ? 1 : 0;
            assertEquals(expected,result.get("score").asInt(),answer);
            var review = call("GET","exams/auth/submissions/"+result.get("submissionId"),null,"USER",200);
            assertEquals("18",firstQuestion(review).at("/alternativeAnswers/0/answerKey").asText());
        }
        assertEquals(original,call("POST",attempt(old)+"/submit",oldAnswers,"USER",200));
        var history = call("GET","exams/auth/submissions/"+original.get("submissionId"),null,"USER",200);
        assertEquals(0,history.at("/result/score").asInt());
        assertEquals("eighteen",firstQuestion(history).at("/answer/answerKey").asText());
        assertTrue(firstQuestion(history).path("alternativeAnswers").isEmpty());
    }

    @Test
    void searchesCatalogByChildIdAndPaginatesRoots() throws Exception {
        call("GET","admin/exams",null,"USER",403);
        call("GET","admin/exams?size=101",null,"ADMIN",400);
        var page = call("GET","admin/exams?q=%23102&skill=reading&scope=SINGLE&status=PUBLISHED",null,"ADMIN",200);
        assertEquals(1,page.get("totalElements").asInt());
        assertEquals(100,page.at("/items/0/resource/resourceId").asLong());
        assertFalse(page.at("/items/0/matched").asBoolean());
        assertEquals(1,page.at("/items/0/children").size());
        assertEquals(102,page.at("/items/0/children/0/resourceId").asLong());
        var emptyPage = call("GET","admin/exams?q=%23102&scope=SINGLE&skill=reading&page=1",null,"ADMIN",200);
        assertEquals(1,emptyPage.get("totalElements").asInt());
        assertTrue(emptyPage.get("items").isEmpty());
    }

    @Test
    void savesWordAndPhraseFromOwnedReviewAndCountsACompletedDeckOnce() throws Exception {
        var started = call("POST",startPath("reading",newSingle("reading")),null,"USER",200);
        var submission = call("POST",attempt(started)+"/submit",
                answers(firstQuestion(started).get("id").asLong(),"tree"),"USER",200);
        String base = "vocabulary/submissions/"+submission.get("submissionId").asLong();
        var position = json.createObjectNode().put("versionId",started.at("/items/0/versionId").asLong())
                .put("fieldPath","/content").put("offset",6);
        var forbidden = http.send(request("POST",base+"/lookup",position,"USER",9805),HttpResponse.BodyHandlers.discarding());
        assertEquals(404,forbidden.statusCode());
        call("POST",base+"/lookup",position.put("offset",7),"USER",400);
        // 'Firms ' occupies six UTF-16 units.
        position.put("offset",6);
        when(tutor.explain("bear","Firms bear the cost.",6,"Firms bear the cost."))
                .thenReturn(new VocabularyTutor.Explanation("gánh chịu","bear the cost","chịu chi phí","verb"));
        var lookup = call("POST",base+"/lookup",position,"USER",200);
        assertEquals(6,lookup.get("phraseStart").asInt());
        assertEquals(lookup,call("POST",base+"/lookup",position,"USER",200));
        verify(tutor).explain("bear","Firms bear the cost.",6,"Firms bear the cost.");
        String save = base+"/lookups/"+lookup.get("id").asLong();
        var word = call("PUT",save+"/WORD",null,"USER",200);
        assertEquals(word,call("PUT",save+"/WORD",null,"USER",200));
        var phrase = call("PUT",save+"/PHRASE",null,"USER",200);
        var entries = call("GET","vocabulary",null,"USER",200);
        assertEquals(2,entries.size());
        var senses = List.of(new EnglishDictionary.Sense("noun","An animal.",null),
                new EnglishDictionary.Sense("verb","To carry.",null));
        when(dictionary.fetch("bear")).thenReturn(List.of(new EnglishDictionary.Entry("bear",
                List.of(new EnglishDictionary.Pronunciation("/beə/",null,null,null)),senses,List.of(),null)));
        when(translator.translate("bear",senses)).thenReturn(List.of(new EnglishDictionary.Sense("noun","An animal.","gấu"),
                new EnglishDictionary.Sense("verb","To carry.","mang")));
        String lookupPath = lookup.get("dictionaryUrl").asText().substring("/api/".length());
        var detail = call("GET",lookupPath,null,"USER",200);
        assertEquals("mang",detail.at("/entries/0/senses/0/meaningVi").asText());
        assertEquals("/beə/",detail.at("/entries/0/pronunciations/0/ipa").asText());
        assertEquals("AVAILABLE",detail.get("status").asText());
        String cardPath = entries.at("/0/contexts/0/dictionaryUrl").asText().substring("/api/".length());
        assertEquals(detail,call("GET",cardPath,null,"USER",200));
        verify(dictionary).fetch("bear");
        // An older card uses the shared definitions without inheriting another context's ranking.
        long oldCard = db.queryForObject("""
                insert into vocabulary_cards(user_id,kind,term) values (901,'WORD','Bear') returning id
                """,Long.class);
        var oldDetail = call("GET","vocabulary/cards/"+oldCard+"/dictionary",null,"USER",200);
        assertEquals("gấu",oldDetail.at("/entries/0/senses/0/meaningVi").asText());
        db.update("delete from vocabulary_cards where id=?",oldCard);
        assertEquals(404,http.send(request("GET",cardPath,null,"USER",9805),HttpResponse.BodyHandlers.discarding()).statusCode());
        assertEquals(404,http.send(request("GET",lookupPath,null,"USER",9805),HttpResponse.BodyHandlers.discarding()).statusCode());
        when(dictionary.fetch("bear the cost")).thenReturn(List.of());
        assertEquals("NOT_FOUND",call("GET",lookupPath+"?kind=PHRASE",null,"USER",200).get("status").asText());
        db.update("delete from vocabulary_dictionary_cache where term='bear'");
        when(translator.translate("bear",senses)).thenThrow(new IllegalStateException("test offline"));
        var partial = call("GET",cardPath,null,"USER",200);
        assertEquals("PARTIAL",partial.get("status").asText());
        assertEquals("To carry.",partial.at("/entries/0/senses/0/definitionEn").asText());
        db.update("delete from vocabulary_dictionary_cache where term='bear'");
        when(dictionary.fetch("bear")).thenThrow(new IllegalStateException("test unavailable"));
        assertEquals("UNAVAILABLE",call("GET",cardPath,null,"USER",200).get("status").asText());
        String session = "vocabulary/reviews/"+java.util.UUID.randomUUID();
        assertEquals(2,call("PUT",session,null,"USER",200).get("cards").size());
        var result = json.createObjectNode();
        result.putArray("knownIds").add(word.get("cardId"));
        result.putArray("savedIds");
        call("PUT",session+"/completion",result,"USER",400);
        result.withArray("savedIds").add(phrase.get("cardId"));
        var done = call("PUT",session+"/completion",result,"USER",200);
        assertEquals(done,call("PUT",session+"/completion",result,"USER",200));
        var calendar = call("GET","activity/calendar",null,"USER",200);
        var events = call("GET","activity/days/"+calendar.get("today").asText(),null,"USER",200);
        var reviews = events.findValuesAsText("type").stream().filter("VOCABULARY_REVIEW"::equals).count();
        assertEquals(1,reviews);
        assertTrue(calendar.get("activeDayCount").asInt()>0);
    }
    private void assertSameProgress(JsonNode first, JsonNode second) {
        ObjectNode a = first.deepCopy(), b = second.deepCopy();
        assertNotNull(a.remove("serverTime"));
        assertNotNull(b.remove("serverTime"));
        assertEquals(a,b);
    }
    String attempt(JsonNode progress) { return "exams/auth/attempts/"+progress.path("attemptId").asLong(); }
    JsonNode firstQuestion(JsonNode attempt) { return attempt.at("/items/0/content/questionGroups/0/questions/0"); }
    ObjectNode answers(long question,String value) {
        ObjectNode body = json.createObjectNode();
        body.putObject("answers").put(Long.toString(question),value);
        return body;
    }

    @Test
    void listsOnlyTheLearnersOpenAttemptsNewestFirst() throws Exception {
        long learner = 9801;
        db.update("insert into users(id,email,user_name,password_hash,created_at) values (?,?,?,?,now())",
                learner,"resume@example.invalid","Resume","unused");
        String path = "exams/auth/attempts?status=IN_PROGRESS";
        var anonymous = HttpRequest.newBuilder(URI.create("http://127.0.0.1:"+port+"/api/"+path)).GET().build();
        assertEquals(401,http.send(anonymous,HttpResponse.BodyHandlers.discarding()).statusCode());
        call("GET","exams/auth/attempts?status=INVALID",null,"USER",400);
        call("POST",startPath("reading",newSingle("reading")),null,"USER",200);
        assertEquals(json.createArrayNode(), learnerGet(path,learner));

        String track = newSingle("listening");
        var single = http.send(request("POST",startPath("listening",track),null,"USER",learner),
                HttpResponse.BodyHandlers.ofString());
        assertEquals(200,single.statusCode(),single.body());
        var singleId = json.readTree(single.body()).get("attemptId");
        var group = http.send(request("POST","exams/auth/groups/100/attempts",null,"USER",learner),
                HttpResponse.BodyHandlers.ofString());
        assertEquals(200,group.statusCode(),group.body());
        var groupId = json.readTree(group.body()).get("attemptId");
        var rows = learnerGet(path,learner);
        assertEquals(2,rows.size());
        assertEquals(groupId,rows.get(0).get("attemptId"));
        assertEquals("FULL",rows.get(0).get("scope").asText());
        assertEquals(100,rows.get(0).get("resourceId").asLong());
        assertEquals(singleId,rows.get(1).get("attemptId"));
        assertEquals("listening",rows.get(1).get("skill").asText());
        assertEquals(track,rows.get(1).get("resourceId").asText());
        assertFalse(rows.get(1).has("answers"));
        assertFalse(rows.get(1).has("items"));
        db.update("update exam_attempts set status='SUBMITTED' where id=?",singleId.asLong());
        db.update("update exam_attempts set status='CANCELLED_BY_CORRECTION' where id=?",groupId.asLong());
        assertEquals(json.createArrayNode(),learnerGet("exams/auth/attempts",learner));
    }

    private JsonNode learnerGet(String path,long learner) throws Exception {
        var response = http.send(request("GET",path,null,"USER",learner),HttpResponse.BodyHandlers.ofString());
        assertEquals(200,response.statusCode(),response.body());
        return json.readTree(response.body());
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
        var scored = call("POST",attempt(old)+"/submit",answers(q,"tree"),"USER",200);
        var pending = call("POST",startPath(skill,id),null,"USER",200);
        var draft = answers(q,"my draft").put("expectedRevision",0);
        assertEquals(1,call("PUT",attempt(pending)+"/answers",draft,"USER",200).path("draftRevision").asInt());
        assertEquals("DRAFT_REVISION_CONFLICT",call("PUT",attempt(pending)+"/answers",draft,"USER",409).path("code").asText());
        var forbidden = http.send(request("GET",attempt(pending),null,"USER",902),HttpResponse.BodyHandlers.ofString());
        assertEquals(404,forbidden.statusCode());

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
        assertEquals("Because",firstQuestion(review).at("/answer/explanation").asText());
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
        assertEquals(1,json.readTree(correctionResponse.body()).path("cancelledAttempts").asInt());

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

        var submitted = call("POST",startPath(skill,id),null,"USER",200);
        long questionId = firstQuestion(submitted).path("id").asLong();
        var scored = call("POST",attempt(submitted)+"/submit",answers(questionId,"tree"),"USER",200);
        var open = call("POST",startPath(skill,id),null,"USER",200);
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

    @Test void writingSubmitAndRetryAreIdempotentAndAbandonedWorkIsRecovered() throws Exception {
        String essay = "A durable queue keeps this particular Writing essay available after a restart.";
        var evaluation = com.youpass.backend.dto.response.writing.WritingEvaluationResult.builder()
                .taskResponseScore(7.0).coherenceScore(7.0).lexicalScore(7.0).grammarScore(7.0).build();
        when(writingAi.evaluateWriting(any(),eq(essay))).thenThrow(new IllegalStateException("test failure"))
                .thenReturn(evaluation);
        long prompt = db.queryForObject("""
                insert into writing_prompts(title,content,task_number) values ('Queue test','Discuss.','TASK2') returning id
                """,Long.class);
        String submit = "writing/auth/prompts/"+prompt+"/submit";
        var body = json.createObjectNode().put("answer",essay).put("duration",123)
                .put("requestId",java.util.UUID.randomUUID().toString());
        var a = http.sendAsync(request("POST",submit,body,"USER",901),HttpResponse.BodyHandlers.ofString());
        var b = http.sendAsync(request("POST",submit,body,"USER",901),HttpResponse.BodyHandlers.ofString());
        var first = a.get(10,TimeUnit.SECONDS);
        var second = b.get(10,TimeUnit.SECONDS);
        assertEquals(202,first.statusCode(),first.body());
        assertEquals(202,second.statusCode(),second.body());
        long id = json.readTree(first.body()).get("submissionId").asLong();
        assertEquals(id,json.readTree(second.body()).get("submissionId").asLong());
        call("POST",submit,body.deepCopy().put("duration",124),"USER",409);
        awaitWritingStatus(id,"FAILED");
        verify(writingAi).evaluateWriting(any(),eq(essay));

        String retry = "writing/auth/submissions/"+id+"/retry";
        var retryBody = json.createObjectNode().put("requestId",java.util.UUID.randomUUID().toString());
        assertEquals(404,http.send(request("POST",retry,retryBody,"USER",902),HttpResponse.BodyHandlers.discarding()).statusCode());
        var retryA = http.sendAsync(request("POST",retry,retryBody,"USER",901),HttpResponse.BodyHandlers.ofString());
        var retryB = http.sendAsync(request("POST",retry,retryBody,"USER",901),HttpResponse.BodyHandlers.ofString());
        assertEquals(202,retryA.get(10,TimeUnit.SECONDS).statusCode());
        assertEquals(202,retryB.get(10,TimeUnit.SECONDS).statusCode());
        awaitWritingStatus(id,"COMPLETED");
        assertEquals(id,call("POST",submit,body,"USER",202).get("submissionId").asLong());
        assertEquals("COMPLETED",call("POST",retry,retryBody,"USER",202).get("status").asText());
        verify(writingAi,org.mockito.Mockito.times(2)).evaluateWriting(any(),eq(essay));
        assertEquals(1,db.queryForObject("select count(*) from writing_feedback where submission_id=?",Integer.class,id));

        var newBody = body.deepCopy().put("requestId",java.util.UUID.randomUUID().toString());
        long newId = call("POST",submit,newBody,"USER",202).get("submissionId").asLong();
        assertNotEquals(id,newId);
        awaitWritingStatus(newId,"COMPLETED");

        // Seed the durable state left by a stopped worker, then let the real dispatcher reclaim it.
        long abandoned = db.queryForObject("""
                insert into submissions(user_id,reference_id,skill_type,answer_data,status,created_at)
                values (901,?,'writing',?,'PROCESSING',now()) returning id
                """,Long.class,prompt,essay);
        var staleToken = java.util.UUID.randomUUID();
        db.update("insert into writing_grading_jobs(submission_id,available_at,claim_token) values (?,now()-interval '1 minute',?)",
                abandoned,staleToken);
        awaitWritingStatus(abandoned,"COMPLETED");
        gradingQueue.fail(new com.youpass.backend.service.writing.WritingGradingQueue.Claim(abandoned,staleToken));
        assertEquals("COMPLETED",call("GET","writing/auth/submissions/"+abandoned,null,"USER",200).get("status").asText());
    }

    @Autowired com.youpass.backend.service.writing.WritingGradingQueue gradingQueue;

    private void awaitWritingStatus(long id,String status) {
        org.awaitility.Awaitility.await().atMost(12,TimeUnit.SECONDS).until(() ->
                status.equals(db.queryForObject("select status from submissions where id=?",String.class,id)));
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
