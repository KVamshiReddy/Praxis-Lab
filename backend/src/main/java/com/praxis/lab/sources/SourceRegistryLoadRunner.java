package com.praxis.lab.sources;

import java.nio.file.Path;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.core.annotation.Order;
import org.springframework.stereotype.Component;

/** Loads the registry at startup when praxis.registry.load=true. */
@Component
@Order(1)
@ConditionalOnProperty(name = "praxis.registry.load", havingValue = "true")
public class SourceRegistryLoadRunner implements ApplicationRunner {

	private final SourceRegistryLoader loader;
	private final Path registryPath;
	private final Path sourcesDir;

	public SourceRegistryLoadRunner(SourceRegistryLoader loader, @Value("${praxis.registry.path}") String registryPath,
			@Value("${praxis.registry.sources-dir}") String sourcesDir) {
		this.loader = loader;
		this.registryPath = Path.of(registryPath);
		this.sourcesDir = Path.of(sourcesDir);
	}

	@Override
	public void run(ApplicationArguments args) {
		loader.load(registryPath, sourcesDir);
	}

}
