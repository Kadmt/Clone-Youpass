package com.youpass.backend;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.datasource.DriverManagerDataSource;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;

import java.util.UUID;

/** Each context gets a fresh schema in the explicitly selected disposable test database. */
public abstract class PostgresIntegrationTest {
    @DynamicPropertySource
    static void database(DynamicPropertyRegistry properties) {
        String url = System.getenv("EXAM_TEST_DATABASE_URL");
        String user = System.getenv("EXAM_TEST_DATABASE_USER");
        String password = System.getenv("EXAM_TEST_DATABASE_PASSWORD");
        String schema = "exam_test_" + UUID.randomUUID().toString().replace("-", "");
        new JdbcTemplate(new DriverManagerDataSource(url, user, password)).execute("create schema " + schema);
        properties.add("spring.datasource.url", () -> url + (url.contains("?") ? "&" : "?") + "currentSchema=" + schema);
        properties.add("spring.datasource.username", () -> user);
        properties.add("spring.datasource.password", () -> password);
        properties.add("jwt.secret", () -> UUID.randomUUID().toString());
        properties.add("gemini.api-key", () -> "test-only");
        properties.add("spring.ai.google.genai.api-key", () -> "test-only");
        properties.add("spring.ai.google.genai.embedding.api-key", () -> "test-only");
        properties.add("spring.ai.vectorstore.pgvector.initialize-schema", () -> "false");
        properties.add("spring.ai.vectorstore.pgvector.schema-validation", () -> "false");
    }
}
