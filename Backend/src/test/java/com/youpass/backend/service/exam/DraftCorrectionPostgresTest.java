package com.youpass.backend.service.exam;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ArrayNode;
import com.fasterxml.jackson.databind.node.ObjectNode;
import com.youpass.backend.PostgresIntegrationTest;
import com.youpass.backend.security.JwtService;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfEnvironmentVariable;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.jdbc.core.JdbcTemplate;

import java.net.URI;
import java.net.http.*;
import java.util.List;
import java.util.concurrent.TimeUnit;

import static org.junit.jupiter.api.Assertions.*;

@SpringBootTest(webEnvironment=SpringBootTest.WebEnvironment.RANDOM_PORT, properties="spring.jpa.show-sql=false")
@EnabledIfEnvironmentVariable(named="EXAM_TEST_DATABASE_URL", matches="jdbc:postgresql:.+")
class DraftCorrectionPostgresTest extends PostgresIntegrationTest {
    @Autowired ObjectMapper json;
    @Autowired JwtService jwt;
    @Autowired JdbcTemplate db;
    @Autowired ExamSnapshots snapshots;
    @LocalServerPort int port;
    final HttpClient http = HttpClient.newHttpClient();

    HttpRequest request(String method, String path, JsonNode body, String role) {
        var builder = HttpRequest.newBuilder(URI.create("http://127.0.0.1:" + port + "/api/" + path));
        if (role != null) builder.header("Authorization", "Bearer " + jwt.generateToken(901L,"editor@example.invalid",role));
        return builder.header("Content-Type","application/json").method(method,
                body == null ? HttpRequest.BodyPublishers.noBody() : HttpRequest.BodyPublishers.ofString(body.toString())).build();
    }

    ObjectNode call(String method, String path, JsonNode body, int expected) throws Exception {
        var result = http.send(request(method,path,body,"ADMIN"), HttpResponse.BodyHandlers.ofString());
        assertEquals(expected,result.statusCode(),result.body());
        return (ObjectNode) json.readTree(result.body());
    }

    String field(String skill) { return skill.equals("reading") ? "passages" : "tracks"; }

    ObjectNode item(String skill, int order) {
        var node = json.createObjectNode().put("orderIndex",order).put("title","Part " + order);
        if (skill.equals("reading")) node.put("content","Passage text");
        else node.put("audioUrl","audio.mp3").put("transcript","Transcript");
        node.putArray("questionGroups").addObject().put("groupType","SHORT_ANSWER").put("orderIndex",1)
                .put("instruction","Instruction").put("imageUrl","map.png").putArray("questions").addObject()
                .put("questionType","SHORT_ANSWER").put("questionText","Question").put("questionNumber",order)
                .putObject("answer").put("answerKey"," Key ").put("explanation","Explanation");
        return node;
    }

    String newGroup(String skill) {
        long id = db.queryForObject("insert into test_groups(title,skill_type) values ('Draft',?) returning id",Long.class,skill);
        snapshots.captureGroup(id,false);
        return "admin/" + skill + "/exams/GROUP/" + id;
    }

    ObjectNode edit(JsonNode editor) {
        ObjectNode request = json.createObjectNode().put("expectedRevision",editor.path("revision").asLong())
                .put("correctionReason","Correct test content");
        request.set("content",editor.path("content").deepCopy());
        return request;
    }

    @ParameterizedTest @ValueSource(strings={"reading","listening"})
    void groupSingleRoundTripAndRetirement(String skill) throws Exception {
        String group = newGroup(skill);
        String field = field(skill);
        var create = edit(call("GET",group,null,200));
        var list = (ArrayNode) create.at("/content/" + field);
        list.add(item(skill,1)).add(item(skill,2));
        var saved = call("PUT",group,create,200);
        assertEquals(2,saved.path("revision").asInt());
        assertEquals(0,saved.path("cancelledAttempts").asInt(-1));
        var first = saved.at("/content/" + field + "/0");
        var second = saved.at("/content/" + field + "/1");
        String single = group.replace("/GROUP/","/SINGLE/").replaceFirst("/[0-9]+$","/" + first.path("id").asLong());
        assertEquals(saved.path("content"),call("GET",group,null,200).path("content"));
        var unchanged = call("PUT",group,edit(saved),200);
        assertEquals(2,unchanged.path("revision").asInt());
        call("PUT",group,create,409);

        var change = edit(call("GET",single,null,200));
        var question = (ObjectNode) change.at("/content/" + field + "/0/questionGroups/0/questions/0");
        long oldQuestionId = question.path("id").asLong();
        question.put("questionText","Revised");
        ((ObjectNode)question.get("answer")).put("answerKey"," NEW ").put("normalizedAnswer","untrusted");
        var revised = call("PUT",single,change,200);
        var newQuestion = revised.at("/content/" + field + "/0/questionGroups/0/questions/0");
        assertNotEquals(oldQuestionId,newQuestion.path("id").asLong());
        assertEquals("new",newQuestion.at("/answer/normalizedAnswer").asText());
        assertEquals("Explanation",newQuestion.at("/answer/explanation").asText());
        assertEquals("map.png",revised.at("/content/" + field + "/0/questionGroups/0/imageUrl").asText());
        assertEquals("Question",db.queryForObject("""
                select content#>>'{questionGroups,0,questions,0,questionText}' from exam_item_versions
                where skill=? and resource_id=? and revision=1
                """,String.class,skill,first.path("id").asLong()));
        var updated = call("GET",group,null,200);
        assertEquals(3,updated.path("revision").asInt());
        assertEquals(second,updated.at("/content/" + field + "/1"));

        var wrong = edit(updated);
        ((ObjectNode) wrong.at("/content/" + field + "/0/questionGroups/0"))
                .put("id",second.at("/questionGroups/0/id").asLong());
        assertTrue(call("PUT",group,wrong,400).toString().contains(field + "[0].questionGroups[0].id"));

        var reorder = edit(updated);
        var parts = (ArrayNode) reorder.at("/content/" + field);
        parts.add(parts.remove(0));
        var ordered = call("PUT",group,reorder,200);
        assertEquals(second.path("id"),ordered.at("/content/" + field + "/0/id"));
        var remove = edit(ordered);
        ((ArrayNode)remove.at("/content/" + field)).remove(1);
        call("PUT",group,remove,200);
        assertEquals("RETIRED",call("GET",single,null,200).path("status").asText());
        call("PUT",single,edit(revised),409);

        var upload = json.createObjectNode().put("targetTestGroupId",updated.path("resourceId").asLong());
        upload.putArray(field).add(item(skill,3));
        call("POST","admin/" + skill + "/confirm-save",upload,200);
        var afterUpload = call("GET",group,null,200).at("/content/" + field);
        assertEquals(2,afterUpload.size());
        assertEquals(second.path("id"),afterUpload.get(0).path("id"));
    }

    @ParameterizedTest @ValueSource(strings={"reading","listening"})
    void protectsStudentEntryPointsAndRollsBackWrites(String skill) throws Exception {
        String group = newGroup(skill);
        var create = edit(call("GET",group,null,200));
        ((ArrayNode)create.at("/content/" + field(skill))).add(item(skill,1));
        var saved = call("PUT",group,create,200);
        long itemId = saved.at("/content/" + field(skill) + "/0/id").asLong();
        String detail = skill + "/auth/" + (skill.equals("reading") ? "passage/" : "tracks/") + itemId;
        var list = http.send(request("GET",skill + "/public/" + field(skill),null,"USER"),HttpResponse.BodyHandlers.ofString());
        assertEquals(200,list.statusCode());
        for (var row : json.readTree(list.body())) assertNotEquals(itemId,row.path("id").asLong());
        assertEquals(404,http.send(request("GET",detail,null,"USER"),HttpResponse.BodyHandlers.ofString()).statusCode());
        assertEquals(404,http.send(request("POST",detail+"/submit?userId=901",json.createObjectNode(),"USER"),
                HttpResponse.BodyHandlers.ofString()).statusCode());
        assertEquals(403,http.send(request("PUT",group,edit(saved),"USER"),HttpResponse.BodyHandlers.ofString()).statusCode());

        String table = ExamSnapshots.itemTable(skill);
        db.update("update " + table + " set editor_status='PUBLISHED' where id=?",itemId);
        var replacement = edit(saved);
        var parts = (ArrayNode) replacement.at("/content/" + field(skill));
        parts.removeAll().add(item(skill,2)); // Writer attempts an insert before checking the removed item's status.
        call("PUT",group,replacement,409);
        assertEquals(saved.path("content"),call("GET",group,null,200).path("content"));
        assertEquals(1,db.queryForObject("select count(*) from "+table+" where test_group_id=?",Integer.class,saved.path("resourceId").asLong()));
        assertEquals(1,db.queryForObject("select count(*) from exam_corrections where skill=? and scope='GROUP' and resource_id=?",
                Integer.class,skill,saved.path("resourceId").asLong()));
        db.update("update exam_group_versions set status='PUBLISHED' where group_id=? and revision=?",saved.path("resourceId").asLong(),saved.path("revision").asLong());
        call("PUT",group,edit(saved),409);
        var retirement = json.createObjectNode().put("expectedRevision",saved.path("revision").asLong())
                .put("correctionReason","Retire published group");
        call("DELETE",group,retirement,409);
    }

    @ParameterizedTest @ValueSource(strings={"reading","listening"})
    void editsIndependentDraftAndValidatesNestedIdentities(String skill) throws Exception {
        var upload = json.createObjectNode();
        upload.putArray(field(skill)).add(item(skill,1));
        var result = call("POST","admin/" + skill + "/confirm-save",upload,200);
        long id = result.at(skill.equals("reading") ? "/passageIds/0" : "/trackIds/0").asLong();
        String path = "admin/" + skill + "/exams/SINGLE/" + id;
        var source = call("GET",path,null,200);
        assertEquals("DRAFT",source.path("status").asText());
        assertTrue(source.path("examGroupId").isNull());
        var change = edit(source);
        String groupsPath = "/content/" + field(skill) + "/0/questionGroups";
        var groups = (ArrayNode) change.at(groupsPath);
        var oldGroup = (ObjectNode) groups.get(0);
        var questions = (ArrayNode) oldGroup.path("questions");
        questions.add(questions.get(0).deepCopy());
        var bad = call("PUT",path,change,400);
        assertEquals("EXAM_VALIDATION_FAILED",bad.path("code").asText());
        assertTrue(bad.at("/issues/0/path").asText().endsWith(".questions[1].id"));
        questions.remove(1);
        var fresh = (ObjectNode) item(skill,2).at("/questionGroups/0");
        fresh.put("orderIndex",2);
        groups.add(fresh);
        var added = call("PUT",path,change,200);
        assertTrue(added.at(groupsPath + "/1/questions/0/answer/id").asLong()>0);
        var rename = edit(added);
        ((ObjectNode)rename.get("content")).put("examTitle","Revised title");
        ((ObjectNode)rename.at("/content/" + field(skill) + "/0")).put("title","Revised title");
        ((ArrayNode)rename.at(groupsPath)).remove(0);
        var edited = call("PUT",path,rename,200);
        assertEquals(1,edited.at(groupsPath).size());
        assertEquals(2,edited.at(groupsPath + "/0/questions/0/questionNumber").asInt());
        assertEquals(edited.path("content"),call("GET",path,null,200).path("content"));
        assertEquals(2,db.queryForObject("""
                select count(*) from exam_corrections where skill=? and scope='SINGLE' and resource_id=?
                and corrected_by='editor@example.invalid' and reason='Correct test content'
                """,Integer.class,skill,id));
    }

    @Test void concurrentGroupAndSingleEditingSameItemHaveOneWinner() throws Exception {
        String group = newGroup("reading");
        var create = edit(call("GET",group,null,200));
        ((ArrayNode)create.at("/content/passages")).add(item("reading",1));
        var saved = call("PUT",group,create,200);
        String single = "admin/reading/exams/SINGLE/" + saved.at("/content/passages/0/id").asLong();
        var groupChange = edit(saved);
        var singleChange = edit(call("GET",single,null,200));
        ((ObjectNode)groupChange.at("/content/passages/0")).put("content","Group edit");
        ((ObjectNode)singleChange.at("/content/passages/0")).put("content","Single edit");
        var a = http.sendAsync(request("PUT",group,groupChange,"ADMIN"),HttpResponse.BodyHandlers.ofString());
        var b = http.sendAsync(request("PUT",single,singleChange,"ADMIN"),HttpResponse.BodyHandlers.ofString());
        var codes = List.of(a.get(10,TimeUnit.SECONDS).statusCode(),b.get(10,TimeUnit.SECONDS).statusCode());
        assertTrue(codes.containsAll(List.of(200,409)),codes.toString());
        assertEquals(3,call("GET",group,null,200).path("revision").asInt());
        assertEquals(2,call("GET",single,null,200).path("revision").asInt());
    }
}
