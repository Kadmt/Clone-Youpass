package com.youpass.backend.security;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.youpass.backend.PostgresIntegrationTest;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfEnvironmentVariable;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.util.ReflectionTestUtils;

import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.time.Duration;
import java.util.UUID;
import java.util.concurrent.TimeUnit;

import static org.junit.jupiter.api.Assertions.*;

@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT, properties = {
        "spring.jpa.defer-datasource-initialization=true", "spring.sql.init.mode=always",
        "spring.sql.init.schema-locations=classpath:exam-editor-legacy.sql", "spring.jpa.show-sql=false"
})
@EnabledIfEnvironmentVariable(named = "EXAM_TEST_DATABASE_URL", matches = "jdbc:postgresql:.+")
class RefreshSessionPostgresTest extends PostgresIntegrationTest {
    @LocalServerPort int port;
    @Autowired ObjectMapper json;
    @Autowired JwtService jwt;
    @Autowired JdbcTemplate db;
    private final HttpClient http = HttpClient.newHttpClient();

    @Test
    void renewsExpiredAccessAndSubmitsTheSameAttemptOnce() throws Exception {
        var registered = register("resume");
        JsonNode credentials = parse(registered,201);
        String oldAccess = credentials.path("accessToken").asText();
        long userId = credentials.path("userId").asLong();
        var claims = jwt.extractClaims(oldAccess);
        assertEquals(Duration.ofMinutes(15).toMillis(),claims.getExpiration().getTime()-claims.getIssuedAt().getTime());
        assertFalse(credentials.has("refreshToken"));
        String setCookie = registered.headers().firstValue("Set-Cookie").orElseThrow();
        assertTrue(setCookie.contains("HttpOnly"));
        assertTrue(setCookie.contains("Secure"));
        assertTrue(setCookie.contains("SameSite=Lax"));
        assertTrue(setCookie.contains("Path=/api/auth"));

        var attempt = parse(send("exams/auth/groups/100/attempts","{}",null,oldAccess),200);
        String submit = "exams/auth/attempts/"+attempt.path("attemptId").asLong()+"/submit";
        var expired = new JwtService();
        ReflectionTestUtils.setField(expired,"secret",ReflectionTestUtils.getField(jwt,"secret"));
        ReflectionTestUtils.setField(expired,"accessExpiration",-60_000L);
        String expiredAccess = expired.generateToken(userId,credentials.path("email").asText(),"USER");
        assertEquals(401,send(submit,"{\"answers\":{}}",null,expiredAccess).statusCode());

        var refreshed = refresh(cookie(registered));
        var renewed = parse(refreshed,200);
        String access = renewed.path("accessToken").asText();
        assertNotEquals(oldAccess,access);
        assertNotEquals(cookie(registered),cookie(refreshed));
        var result = parse(send(submit,"{\"answers\":{}}",null,access),200);
        var retry = parse(send(submit,"{\"answers\":{}}",null,access),200);
        assertEquals(attempt.path("attemptId"),result.path("attemptId"));
        assertEquals(result.path("submissionId"),retry.path("submissionId"));

        var logout = send("auth/logout","{}",cookie(refreshed),null);
        assertEquals(204,logout.statusCode());
        assertTrue(logout.headers().firstValue("Set-Cookie").orElseThrow().contains("Max-Age=0"));
        assertEquals("REFRESH_SESSION_INVALID",parse(refresh(cookie(refreshed)),401).path("code").asText());
    }

    @Test
    void concurrentReuseRevokesTheSessionAndLeavesOtherSessionsActive() throws Exception {
        var registered = register("rotate");
        JsonNode account = parse(registered,201);
        String firstCookie = cookie(registered);
        var login = send("auth/login",json.createObjectNode().put("email",account.path("email").asText())
                .put("password","test-password").toString(),null,null);
        parse(login,200);
        var first = http.sendAsync(request("auth/refresh","{}",firstCookie,null,"application/json"),HttpResponse.BodyHandlers.ofString());
        var second = http.sendAsync(request("auth/refresh","{}",firstCookie,null,"application/json"),HttpResponse.BodyHandlers.ofString());
        var a = first.get(15,TimeUnit.SECONDS);
        var b = second.get(15,TimeUnit.SECONDS);
        var success = a.statusCode()==200 ? a : b;
        var replay = a.statusCode()==200 ? b : a;
        parse(success,200);
        parse(replay,401);
        parse(refresh(cookie(success)),401);
        parse(refresh(cookie(login)),200);
    }

    @Test
    void rejectsExpiredSessionsAndNonJsonRequests() throws Exception {
        var registered = register("expire");
        long userId = parse(registered,201).path("userId").asLong();
        String token = cookie(registered);
        var form = http.send(request("auth/logout","action=logout",token,null,"application/x-www-form-urlencoded"),
                HttpResponse.BodyHandlers.ofString());
        assertEquals(415,form.statusCode());
        var rotated = refresh(token);
        parse(rotated,200);
        db.update("update auth_refresh_sessions set expires_at=now()-interval '1 second' where user_id=?",userId);
        parse(refresh(cookie(rotated)),401);
        parse(refresh(null),401);
    }

    private HttpResponse<String> register(String name) throws Exception {
        return send("auth/register",json.createObjectNode().put("email",name+"-"+UUID.randomUUID()+"@test.invalid")
                .put("password","test-password").put("username",name).toString(),null,null);
    }

    private HttpResponse<String> refresh(String cookie) throws Exception {
        return send("auth/refresh","{}",cookie,null);
    }

    private HttpResponse<String> send(String path, String body, String cookie, String access) throws Exception {
        return http.send(request(path,body,cookie,access,"application/json"),HttpResponse.BodyHandlers.ofString());
    }

    private HttpRequest request(String path, String body, String cookie, String access, String contentType) {
        var request = HttpRequest.newBuilder(URI.create("http://127.0.0.1:"+port+"/api/"+path))
                .header("Content-Type",contentType);
        if (cookie != null) request.header("Cookie",cookie);
        if (access != null) request.header("Authorization","Bearer "+access);
        return request.POST(HttpRequest.BodyPublishers.ofString(body)).build();
    }

    private JsonNode parse(HttpResponse<String> response, int status) throws Exception {
        assertEquals(status,response.statusCode(),response.body());
        return json.readTree(response.body());
    }

    private String cookie(HttpResponse<?> response) {
        return response.headers().firstValue("Set-Cookie").orElseThrow().split(";",2)[0];
    }
}
