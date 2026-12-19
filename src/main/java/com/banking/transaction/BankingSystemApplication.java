package com.banking.transaction;

import com.banking.transaction.config.LocalEnvironmentBootstrap;
import com.banking.transaction.config.PrimaryDatabaseSafetyInitializer;
import org.springframework.boot.SpringApplication;
import org.springframework.boot.WebApplicationType;
import org.springframework.boot.autoconfigure.SpringBootApplication;

import java.nio.file.Path;
import java.util.Arrays;

@SpringBootApplication
public class BankingSystemApplication {

	public static void main(String[] args) {
		LocalEnvironmentBootstrap.initialize(Path.of(".env"));
		SpringApplication application =
				new SpringApplication(BankingSystemApplication.class);
		if (isBenchmarkCliMode(args)) {
			application.setWebApplicationType(WebApplicationType.NONE);
		}
		application.addInitializers(new PrimaryDatabaseSafetyInitializer());
		application.run(args);
	}

	private static boolean isBenchmarkCliMode(String[] args) {
		if ("true".equalsIgnoreCase(System.getProperty("app.benchmark.run"))
				|| "true".equalsIgnoreCase(System.getenv("APP_BENCHMARK_RUN"))) {
			return true;
		}
		if (args == null) {
			return false;
		}
		return Arrays.stream(args)
				.anyMatch(arg -> "--app.benchmark.run=true".equalsIgnoreCase(arg));
	}

}
