package com.praxis.lab.jobtask;

import java.nio.file.Path;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

@Configuration
class JobTaskConfig {

	@Bean
	JobTaskCatalog jobTaskCatalog(@Value("${praxis.tasks.file}") String file) {
		return JobTaskCatalog.load(Path.of(file));
	}

}
