package com.praxis.lab.ingest;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.ArrayList;
import java.util.HexFormat;
import java.util.List;
import java.util.Locale;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;
import org.springframework.transaction.support.TransactionTemplate;

/**
 * Validates, extracts, chunks and stores every registered source file. Safe to re-run: a source whose file hash
 * is unchanged is skipped; a changed file has its chunks replaced. Rejected files are never ingested.
 */
@Service
public class IngestionService {

	private static final Logger log = LoggerFactory.getLogger(IngestionService.class);
	/** A section counts as "found" only with real content, not just a heading or TOC line. */
	static final int MIN_SECTION_TOKENS = 100;

	public enum Outcome { INGESTED, UNCHANGED, REJECTED, MISSING, FAILED }

	public record SourceReport(int registryNo, String file, Outcome outcome, int chunks, List<String> sections,
			List<String> warnings) {
	}

	private final ChunkRepository repository;
	private final TransactionTemplate tx;

	public IngestionService(ChunkRepository repository, TransactionTemplate tx) {
		this.repository = repository;
		this.tx = tx;
	}

	public List<SourceReport> ingestAll(Path dir) {
		return ingestAll(dir, false);
	}

	/** @param force re-extract even when the file hash is unchanged (use after changing extraction logic). */
	public List<SourceReport> ingestAll(Path dir, boolean force) {
		List<SourceReport> reports = new ArrayList<>();
		for (ChunkRepository.SourceForIngest s : repository.sources()) {
			try {
				reports.add(ingest(dir, s, force));
			}
			catch (RuntimeException e) {
				log.error("Ingest failed for row {} ({})", s.registryNo(), s.localFilename(), e);
				reports.add(new SourceReport(s.registryNo(), s.localFilename(), Outcome.FAILED, s.chunkCount(),
						List.of(), List.of("error: " + e.getMessage())));
			}
		}
		log.info("Ingestion report for {}\n{}", dir.toAbsolutePath().normalize(), format(reports));
		return reports;
	}

	private SourceReport ingest(Path dir, ChunkRepository.SourceForIngest s, boolean force) {
		Path file = dir.resolve(s.localFilename());
		if (!Files.isRegularFile(file)) {
			return new SourceReport(s.registryNo(), s.localFilename(), Outcome.MISSING, s.chunkCount(), List.of(),
					List.of("file not found in " + dir));
		}
		byte[] bytes = read(file);
		String hash = sha256(bytes);
		boolean pdf = s.localFilename().toLowerCase(Locale.ROOT).endsWith(".pdf");
		String raw = pdf ? null : new String(bytes, StandardCharsets.ISO_8859_1);

		// Cheap checks first (size, viewer marker) so stubs are rejected even if unchanged.
		if (!pdf && FileValidator.isFiling(s.localFilename(), s.docType())
				&& (bytes.length < FileValidator.MIN_FILING_BYTES || raw.contains(FileValidator.VIEWER_MARKER))) {
			List<String> reasons = FileValidator.validate(s.localFilename(), s.docType(), bytes.length, raw,
					HtmlExtractor.visibleText(HtmlExtractor.extract(bytes)));
			return rejected(s, reasons);
		}
		if (!force && hash.equals(s.contentHash()) && s.chunkCount() > 0) {
			return summarize(s, Outcome.UNCHANGED, List.of());
		}

		List<Block> blocks = pdf ? PdfExtractor.extract(bytes) : HtmlExtractor.extract(bytes);
		List<String> reasons = FileValidator.validate(s.localFilename(), s.docType(), bytes.length, raw,
				HtmlExtractor.visibleText(blocks));
		if (!reasons.isEmpty()) {
			return rejected(s, reasons);
		}

		List<Block.Labeled> labeled = label(blocks, s, pdf);
		List<ChunkRepository.StoredChunk> chunks = Chunker.chunk(labeled).stream()
			.map(c -> new ChunkRepository.StoredChunk(c, ContextHeader.build(s.companyOrPublisher(), s.docType(),
					s.period(), c.section(), c.subsection(), c.units()), headingWords(c)))
			.toList();
		tx.executeWithoutResult(status -> repository.replaceChunks(s.id(), chunks, hash));
		return summarize(s, Outcome.INGESTED, List.of());
	}

	/** Note title plus table title / nearest heading line; indexed with extra weight (V5). */
	static String headingWords(Chunker.Chunk c) {
		List<String> parts = new ArrayList<>();
		if (c.subsection() != null) {
			parts.add(c.subsection());
		}
		if (c.heading() != null && !c.heading().equals(c.subsection())) {
			parts.add(c.heading());
		}
		return parts.isEmpty() ? null : String.join(" | ", parts);
	}

	static List<Block.Labeled> label(List<Block> blocks, ChunkRepository.SourceForIngest s, boolean pdf) {
		List<Block.Labeled> out = new ArrayList<>(blocks.size());
		if (pdf) {
			blocks.forEach(b -> out.add(new Block.Labeled(s.title(), b)));
			return out;
		}
		SectionDetector detector = new SectionDetector(s.docType());
		for (Block b : blocks) {
			if (b instanceof Block.Paragraph p) {
				detector.accept(p.text());
			}
			String note = detector.currentNote();
			// "NOTE 2" then "SEGMENT INFORMATION": give the number line the full note label too.
			if (note != null && !out.isEmpty()) {
				Block.Labeled last = out.get(out.size() - 1);
				if (last.subsection() != null && note.startsWith(last.subsection() + " ")
						&& last.section().equals(detector.current())) {
					out.set(out.size() - 1, new Block.Labeled(last.section(), note, last.block()));
				}
			}
			out.add(new Block.Labeled(detector.current(), note, b));
		}
		return out;
	}

	private SourceReport rejected(ChunkRepository.SourceForIngest s, List<String> reasons) {
		List<String> w = new ArrayList<>();
		reasons.forEach(r -> w.add("REJECTED: " + r));
		if (s.chunkCount() > 0) {
			w.add("kept " + s.chunkCount() + " chunks from an earlier ingest (not deleted)");
		}
		return new SourceReport(s.registryNo(), s.localFilename(), Outcome.REJECTED, s.chunkCount(), List.of(), w);
	}

	private SourceReport summarize(ChunkRepository.SourceForIngest s, Outcome outcome, List<String> extra) {
		List<ChunkRepository.SectionStat> stats = repository.sectionStats(s.id());
		List<String> sections = new ArrayList<>();
		int chunks = 0;
		for (ChunkRepository.SectionStat st : stats) {
			chunks += st.chunks();
			if (st.tokens() >= MIN_SECTION_TOKENS) {
				sections.add(st.section() + " (" + st.chunks() + ")");
			}
		}
		List<String> warnings = new ArrayList<>(extra);
		String type = s.docType() == null ? "" : s.docType().toUpperCase(Locale.ROOT);
		if (type.startsWith("10-K")) {
			requireSection(stats, "Item 1A ", "no Item 1A Risk Factors section found", warnings);
			requireSection(stats, "Item 8 ", "no Item 8 Financial Statements section found", warnings);
		}
		else if (type.startsWith("10-Q")) {
			requireSection(stats, "Part II Item 1A ", "no Part II Item 1A Risk Factors section found", warnings);
			requireSection(stats, "Part I Item 1 ", "no Part I Item 1 Financial Statements section found", warnings);
		}
		if (stats.stream().anyMatch(st -> st.section().endsWith(SectionDetector.CROSS_REF))) {
			warnings.add("NOTE: cross-reference layout; MD&A / financial statements labeled by their own headings");
		}
		int big = repository.oversizedChunks(s.id());
		if (big > 0) {
			warnings.add(big + " chunk(s) over " + Chunker.MAX_TOKENS + " tokens (single table rows kept whole)");
		}
		return new SourceReport(s.registryNo(), s.localFilename(), outcome, chunks, sections, warnings);
	}

	private static void requireSection(List<ChunkRepository.SectionStat> stats, String prefix, String message,
			List<String> warnings) {
		int tokens = stats.stream().filter(st -> st.section().startsWith(prefix))
			.mapToInt(ChunkRepository.SectionStat::tokens).sum();
		if (tokens == 0) {
			warnings.add("FLAG: " + message);
		}
		else if (tokens < MIN_SECTION_TOKENS) {
			warnings.add("FLAG: " + message + " (heading present, only ~" + tokens
					+ " tokens of text, e.g. a 'no material changes' reference)");
		}
	}

	static String format(List<SourceReport> reports) {
		StringBuilder sb = new StringBuilder();
		int total = 0;
		for (SourceReport r : reports) {
			total += r.outcome() == Outcome.REJECTED ? 0 : r.chunks();
			sb.append(String.format("  #%02d %-45s %-9s %5d chunks%n", r.registryNo(), r.file(), r.outcome(),
					r.chunks()));
			if (!r.sections().isEmpty()) {
				sb.append("        sections: ").append(String.join("; ", r.sections())).append('\n');
			}
			r.warnings().forEach(w -> sb.append("        ").append(w).append('\n'));
		}
		long ok = reports.stream().filter(r -> r.outcome() == Outcome.INGESTED || r.outcome() == Outcome.UNCHANGED)
			.count();
		long rejected = reports.stream().filter(r -> r.outcome() == Outcome.REJECTED).count();
		sb.append(String.format("  Totals: %d sources searchable, %d rejected, %d other; %d chunks%n", ok, rejected,
				reports.size() - ok - rejected, total));
		return sb.toString();
	}

	private static byte[] read(Path f) {
		try {
			return Files.readAllBytes(f);
		}
		catch (IOException e) {
			throw new UncheckedIOException(e);
		}
	}

	static String sha256(byte[] bytes) {
		try {
			return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(bytes));
		}
		catch (NoSuchAlgorithmException e) {
			throw new IllegalStateException(e);
		}
	}

}
