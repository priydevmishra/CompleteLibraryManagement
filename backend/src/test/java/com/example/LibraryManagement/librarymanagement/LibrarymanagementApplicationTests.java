package com.example.LibraryManagement.librarymanagement;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfEnvironmentVariable;
import org.springframework.boot.test.context.SpringBootTest;

/**
 * Starts the WHOLE application, so it needs a running MySQL, Redis, the local secrets and AWS access.
 * It is skipped by default; run it with RUN_INTEGRATION_TESTS=true when those are available.
 * All other tests in this project run without any external service.
 */
@SpringBootTest
@EnabledIfEnvironmentVariable(named = "RUN_INTEGRATION_TESTS", matches = "true")
class LibrarymanagementApplicationTests {

	@Test
	void contextLoads() {
	}

}
