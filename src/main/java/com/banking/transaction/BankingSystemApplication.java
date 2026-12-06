package com.banking.transaction;

import com.banking.transaction.config.LocalEnvironmentBootstrap;
import com.banking.transaction.config.PrimaryDatabaseSafetyInitializer;
import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;

import java.nio.file.Path;

@SpringBootApplication
public class BankingSystemApplication {

	public static void main(String[] args) {
		LocalEnvironmentBootstrap.initialize(Path.of(".env"));
		SpringApplication application =
				new SpringApplication(BankingSystemApplication.class);
		application.addInitializers(new PrimaryDatabaseSafetyInitializer());
		application.run(args);
	}

}
