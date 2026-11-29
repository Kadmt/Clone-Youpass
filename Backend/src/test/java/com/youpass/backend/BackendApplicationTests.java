package com.youpass.backend;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfEnvironmentVariable;
import org.springframework.boot.test.context.SpringBootTest;

@SpringBootTest
@EnabledIfEnvironmentVariable(named="EXAM_TEST_DATABASE_URL", matches="jdbc:postgresql:.+")
class BackendApplicationTests extends PostgresIntegrationTest {

	@Test
	void contextLoads() {
	}

}
