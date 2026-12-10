package com.rag.decision.modular;

import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.boot.context.properties.ConfigurationPropertiesScan;

@SpringBootApplication
@ConfigurationPropertiesScan
public class ModularDecisionRagApplication {

	public static void main(String[] args) {
		SpringApplication.run(ModularDecisionRagApplication.class, args);
	}

}
