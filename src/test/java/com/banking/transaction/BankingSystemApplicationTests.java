package com.banking.transaction;

import com.banking.transaction.config.TestDatabaseSafetyInitializer;
import org.junit.jupiter.api.Test;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.context.ContextConfiguration;

@SpringBootTest
@ContextConfiguration(initializers = TestDatabaseSafetyInitializer.class)
class BankingSystemApplicationTests {

	@Test
	void contextLoads() {
	}

}
