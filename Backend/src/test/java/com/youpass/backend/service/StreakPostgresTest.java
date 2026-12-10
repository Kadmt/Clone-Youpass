package com.youpass.backend.service;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.youpass.backend.PostgresIntegrationTest;
import com.youpass.backend.security.JwtService;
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
import java.time.LocalDate;
import java.time.LocalTime;
import java.time.ZoneId;
import java.time.ZoneOffset;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT, properties = {
        "spring.jpa.show-sql=false", "app.streak.legacy-time-zone=UTC"
})
@EnabledIfEnvironmentVariable(named = "EXAM_TEST_DATABASE_URL", matches = "jdbc:postgresql:.+")
class StreakPostgresTest extends PostgresIntegrationTest {
    private static final ZoneId VIETNAM = ZoneId.of("Asia/Ho_Chi_Minh");
    private final HttpClient client = HttpClient.newHttpClient();

    @LocalServerPort int port;
    @Autowired JdbcTemplate db;
    @Autowired JwtService jwt;
    @Autowired ObjectMapper json;

    @Test void usesVietnamDaysAndOnlyTheAuthenticatedUsersSubmissions() throws Exception {
        LocalDate today = LocalDate.now(VIETNAM);
        long learner = user("learner");
        long other = user("other");
        assertEquals(401, get(null).statusCode());
        assertEquals(json.readTree("""
                {"currentStreak":0,"longestStreak":0,"lastActivityDate":null,"activeToday":false}
                """), summary(learner));

        var lateYesterdayInVietnam = today.minusDays(1).atTime(23,59).atZone(VIETNAM);
        db.update("""
                insert into submissions(user_id,skill_type,created_at,status,answer_data,streak_received_at)
                values (?,'reading',?,'COMPLETED','{}',null)
                """,learner,lateYesterdayInVietnam.withZoneSameInstant(ZoneOffset.UTC).toLocalDateTime());
        received(learner,"listening","COMPLETED",today.minusDays(2),LocalTime.NOON);
        for (int daysAgo : List.of(6,7,8,9))
            received(learner,"reading","COMPLETED",today.minusDays(daysAgo),LocalTime.NOON);
        received(other,"reading","COMPLETED",today,LocalTime.MIDNIGHT);
        received(learner,"speaking","COMPLETED",today,LocalTime.MIDNIGHT);

        var pendingToday = summary(learner);
        assertEquals(2,pendingToday.path("currentStreak").asInt());
        assertEquals(4,pendingToday.path("longestStreak").asInt());
        assertFalse(pendingToday.path("activeToday").asBoolean());
        assertEquals(today.minusDays(1).toString(),pendingToday.path("lastActivityDate").asText());

        received(learner,"writing","FAILED",today,LocalTime.of(0,1));
        received(learner,"writing","PROCESSING",today,LocalTime.of(0,2));
        var active = summary(learner);
        assertEquals(3,active.path("currentStreak").asInt());
        assertEquals(4,active.path("longestStreak").asInt());
        assertEquals(today.toString(),active.path("lastActivityDate").asText());
        assertTrue(active.path("activeToday").asBoolean());
        assertEquals(1,summary(other).path("currentStreak").asInt());
    }

    @Test void expiresCurrentStreakAndNewInsertsUseDatabaseReceiptTimestamp() throws Exception {
        LocalDate today = LocalDate.now(VIETNAM);
        long learner = user("old");
        received(learner,"listening","COMPLETED",today.minusDays(2),LocalTime.NOON);
        received(learner,"listening","COMPLETED",today.minusDays(3),LocalTime.NOON);
        var expired = summary(learner);
        assertEquals(0,expired.path("currentStreak").asInt());
        assertEquals(2,expired.path("longestStreak").asInt());
        assertFalse(expired.path("activeToday").asBoolean());

        db.update("insert into submissions(user_id,skill_type,created_at,status,answer_data) values (?,'reading',now(),'COMPLETED','{}')",learner);
        assertEquals(1,summary(learner).path("currentStreak").asInt());
        assertEquals(1,db.queryForObject("""
                select count(*) from submissions where user_id=? and skill_type='reading' and streak_received_at is not null
                """,Integer.class,learner));
    }

    @Test void completedReviewAloneCreatesOneLearningDayAndContributesToStreak() throws Exception {
        long learner = user("cards-only");
        var day = LocalDate.now(VIETNAM);
        var noon = day.atTime(12,0).atZone(VIETNAM).toOffsetDateTime();
        db.update("""
                insert into vocabulary_review_sessions(id,user_id,card_ids,saved_ids,completed_at)
                values (?,?,array[1,2]::bigint[],array[]::bigint[],?)
                """,java.util.UUID.randomUUID(),learner,noon);
        db.update("insert into vocabulary_review_sessions(id,user_id,card_ids) values (?,?,array[1]::bigint[])",
                java.util.UUID.randomUUID(),learner);
        assertTrue(summary(learner).get("activeToday").asBoolean());
        assertEquals(1,summary(learner).get("currentStreak").asInt());
        received(learner,"writing","PROCESSING",day,LocalTime.NOON);
        assertEquals(1,summary(learner).get("currentStreak").asInt());
    }

    private long user(String name) {
        return db.queryForObject("""
                insert into users(email,user_name,password_hash,created_at) values (?,?, 'unused',now()) returning id
                """,Long.class,name+"@test.invalid",name);
    }

    private void received(long userId,String skill,String status,LocalDate day,LocalTime time) {
        var instant = day.atTime(time).atZone(VIETNAM).toOffsetDateTime();
        db.update("""
                insert into submissions(user_id,skill_type,created_at,status,answer_data,streak_received_at)
                values (?,?,now(),?,'{}',?)
                """,userId,skill,status,instant);
    }

    private HttpResponse<String> get(Long userId) throws Exception {
        var request = HttpRequest.newBuilder(URI.create("http://127.0.0.1:"+port+"/api/streak"));
        if (userId != null) request.header("Authorization","Bearer "+jwt.generateToken(userId,"learner@test.invalid","USER"));
        return client.send(request.GET().build(),HttpResponse.BodyHandlers.ofString());
    }

    private JsonNode summary(long userId) throws Exception {
        var response = get(userId);
        assertEquals(200,response.statusCode(),response.body());
        return json.readTree(response.body());
    }
}
