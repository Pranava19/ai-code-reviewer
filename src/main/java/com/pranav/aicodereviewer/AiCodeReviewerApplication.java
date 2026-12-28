package com.pranav.aicodereviewer;

import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.scheduling.annotation.EnableAsync;

@EnableAsync
@SpringBootApplication
public class AiCodeReviewerApplication {

	public static void main(String[] args) {
		SpringApplication.run(AiCodeReviewerApplication.class, args);
	}

}
