package com.careguide.document_intelligence;

import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.scheduling.annotation.EnableAsync;

@EnableAsync
@SpringBootApplication
public class DocumentIntelligenceApplication {

	public static void main(String[] args) {
		SpringApplication.run(DocumentIntelligenceApplication.class, args);
	}

}
