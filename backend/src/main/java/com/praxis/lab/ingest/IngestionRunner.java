package com.praxis.lab.ingest;

import java.nio.file.Path;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.core.annotation.Order;
import org.springframework.stereotype.Component;

/** Ingests source files at startup when praxis.ingest=true. Runs after the registry loader. */
@Component
@Order(2)
@ConditionalOnProperty(name = "praxis.ingest", havingValue = "true")
public class IngestionRunner implements ApplicationRunner {

	private final IngestionService service;
	private final Path sourcesDir;
	private final boolean force;

	public IngestionRunner(IngestionService service, @Value("${praxis.registry.sources-dir}") String sourcesDir,
			@Value("${praxis.ingest-force:false}") boolean force) {
		this.service = service;
		this.sourcesDir = Path.of(sourcesDir);
		this.force = force;
	}

	@Override
	public void run(ApplicationArguments args) {
		service.ingestAll(sourcesDir, force);
	}

}
