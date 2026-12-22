package com.praxis.lab.sources;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;
import java.util.stream.Stream;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** Upserts every registry row by registry_no; safe to run repeatedly. */
@Service
public class SourceRegistryLoader {

	private static final Logger log = LoggerFactory.getLogger(SourceRegistryLoader.class);
	static final String STATUS_ACTIVE = "active";

	private final SourceRepository repository;

	public SourceRegistryLoader(SourceRepository repository) {
		this.repository = repository;
	}

	/** Loads the registry without checking files on disk. */
	@Transactional
	public int load(Path registryFile) {
		return load(registryFile, null).resolutions().size();
	}

	/**
	 * Loads the registry. When sourcesDir is given, local_filename is set to the actual file on disk
	 * (exact generated name first, else the single file with the row's two-digit prefix).
	 */
	@Transactional
	public LocalFileResolver.Report load(Path registryFile, Path sourcesDir) {
		String markdown;
		try {
			markdown = Files.readString(registryFile, StandardCharsets.UTF_8);
		}
		catch (IOException e) {
			throw new UncheckedIOException("Cannot read source registry " + registryFile.toAbsolutePath(), e);
		}
		List<RegistryEntry> entries = RegistryParser.parse(markdown);
		LocalFileResolver.Report report = LocalFileResolver.resolve(entries, listFiles(sourcesDir));
		Map<Integer, String> filenames = report.resolutions().stream()
			.collect(Collectors.toMap(LocalFileResolver.Resolution::registryNo,
					LocalFileResolver.Resolution::filename));

		for (RegistryEntry e : entries) {
			repository.upsert(withFilename(e, filenames.get(e.registryNo())), STATUS_ACTIVE);
		}
		log.info("Source registry loaded from {}: {} rows upserted, {} rows in sources",
				registryFile.toAbsolutePath().normalize(), entries.size(), repository.count());
		if (sourcesDir != null) {
			logReport(sourcesDir, report);
		}
		return report;
	}

	private static List<String> listFiles(Path dir) {
		if (dir == null) {
			return List.of();
		}
		if (!Files.isDirectory(dir)) {
			log.warn("Sources directory {} does not exist; every row will be reported as missing",
					dir.toAbsolutePath().normalize());
			return List.of();
		}
		try (Stream<Path> s = Files.list(dir)) {
			return s.filter(Files::isRegularFile).map(p -> p.getFileName().toString()).sorted().toList();
		}
		catch (IOException e) {
			throw new UncheckedIOException("Cannot list " + dir.toAbsolutePath(), e);
		}
	}

	private static RegistryEntry withFilename(RegistryEntry e, String filename) {
		return new RegistryEntry(e.registryNo(), e.companyOrPublisher(), e.title(), e.docType(), e.period(), e.url(),
				e.owner(), e.version(), e.dateAdded(), e.expiryDate(), e.license(), e.notes(), filename);
	}

	private static void logReport(Path dir, LocalFileResolver.Report r) {
		log.info("File reconciliation against {}: {} exact, {} by prefix, {} missing, {} ambiguous, {} unmatched files",
				dir.toAbsolutePath().normalize(), r.with(LocalFileResolver.Match.EXACT).size(),
				r.with(LocalFileResolver.Match.PREFIX).size(), r.with(LocalFileResolver.Match.MISSING).size(),
				r.with(LocalFileResolver.Match.AMBIGUOUS).size(), r.unmatchedFiles().size());
		r.with(LocalFileResolver.Match.PREFIX).forEach(x -> log.info("  row {}: matched by prefix -> {} (generated {})",
				x.registryNo(), x.filename(), x.generatedName()));
		r.with(LocalFileResolver.Match.MISSING).forEach(x -> log.warn("  row {}: no file (expected {})",
				x.registryNo(), x.generatedName()));
		r.with(LocalFileResolver.Match.AMBIGUOUS).forEach(x -> log.warn("  row {}: prefix matches several files {}",
				x.registryNo(), x.candidates()));
		r.unmatchedFiles().forEach(f -> log.warn("  file {}: no matching registry row", f));
	}

}
