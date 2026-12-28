package com.praxis.lab.tutor.gold;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.math.BigDecimal;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.core.annotation.Order;
import org.springframework.stereotype.Component;

import com.praxis.lab.tutor.TutorResponse;
import com.praxis.lab.tutor.TutorService;
import com.praxis.lab.tutor.UsageLedger;
import com.praxis.lab.tutor.gold.GoldScorer.Verdict;

/**
 * Asks every gold question through the real tutor as the seeded "Gold Runner (seeded)" student, scores the answers
 * and prints a report, also written to the reports directory. Start with scripts/gold-run.sh.
 */
@Component
@Order(11)
@ConditionalOnProperty(name = "praxis.gold", havingValue = "true")
public class GoldRunner implements ApplicationRunner {

	static final String GOLD_EMAIL = "gold-runner@example.com";
	private static final int ANSWER_CHARS = 1200;

	record Row(GoldQuestion q, TutorService.Traced traced, GoldScorer.Score score, String error) {
	}

	private final TutorService tutor;
	private final UsageLedger ledger;
	private final Path questionsFile;
	/** "gold" or "heldout": names the report and its title. */
	private final String setName;
	private final Path reportsDir;
	/** Question ids to run; empty runs all. */
	private final java.util.Set<Integer> onlyIds;

	/**
	 * --praxis.gold.file picks the question set: empty or "gold" for gold-file, "heldout" for gold-heldout-file, or a
	 * path to another .yml file in the same format.
	 */
	public GoldRunner(TutorService tutor, UsageLedger ledger, @Value("${praxis.gold-file}") String questionsFile,
			@Value("${praxis.gold-heldout-file}") String heldoutFile, @Value("${praxis.gold.file:}") String fileChoice,
			@Value("${praxis.gold-reports-dir}") String reportsDir, @Value("${praxis.gold-ids:}") String onlyIds) {
		this.tutor = tutor;
		this.ledger = ledger;
		String choice = fileChoice == null ? "" : fileChoice.strip();
		if (choice.isEmpty() || choice.equalsIgnoreCase("gold")) {
			this.questionsFile = Path.of(questionsFile);
			this.setName = "gold";
		}
		else if (choice.equalsIgnoreCase("heldout")) {
			this.questionsFile = Path.of(heldoutFile);
			this.setName = "heldout";
		}
		else if (choice.endsWith(".yml") || choice.endsWith(".yaml")) {
			this.questionsFile = Path.of(choice);
			this.setName = "custom";
		}
		else {
			throw new IllegalArgumentException(
					"praxis.gold.file must be gold, heldout or a .yml path, not '" + choice + "'");
		}
		this.reportsDir = Path.of(reportsDir);
		this.onlyIds = parseIds(onlyIds);
	}

	static java.util.Set<Integer> parseIds(String ids) {
		return java.util.Arrays.stream(ids == null ? new String[0] : ids.split(","))
			.map(String::strip)
			.filter(x -> !x.isEmpty())
			.map(Integer::valueOf)
			.collect(java.util.stream.Collectors.toUnmodifiableSet());
	}

	@Override
	public void run(ApplicationArguments args) {
		long student = ledger.seededStudentId(GOLD_EMAIL)
			.orElseThrow(() -> new IllegalStateException("seeded gold runner student is missing (V7 migration)"));
		List<Row> rows = new ArrayList<>();
		for (GoldQuestion q : GoldSet.load(questionsFile)) {
			if (!onlyIds.isEmpty() && !onlyIds.contains(q.id())) {
				continue;
			}
			try {
				TutorService.Traced t = tutor.askTraced(student, q.question());
				rows.add(new Row(q, t, GoldScorer.score(q, t.response()), null));
			}
			catch (RuntimeException e) {
				rows.add(new Row(q, null, new GoldScorer.Score(Verdict.FAIL, "error: " + e.getMessage()), e.toString()));
			}
		}
		System.out.println("Question set: " + setName + " (" + questionsFile + ")");
		String report = report(rows, LocalDateTime.now(), title(setName, questionsFile));
		System.out.println(report);
		write(report);
	}

	static String title(String setName, Path file) {
		return switch (setName) {
			case "gold" -> "Gold question report";
			case "heldout" -> "Held-out question report (not for tuning)";
			default -> "Question report: " + file;
		};
	}

	static String report(List<Row> rows, LocalDateTime when) {
		return report(rows, when, "Gold question report");
	}

	static String report(List<Row> rows, LocalDateTime when, String title) {
		StringBuilder sb = new StringBuilder();
		sb.append("# ").append(title).append("\n\n").append("Run: ").append(when.withNano(0)).append("\n\n");
		sb.append("| # | Type | Result | Status | Cost (USD) | Detail | Warning |\n|---|---|---|---|---|---|---|\n");
		int in = 0;
		int out = 0;
		BigDecimal cost = BigDecimal.ZERO;
		Map<GoldQuestion.Type, int[]> byType = new LinkedHashMap<>();
		for (Row row : rows) {
			TutorResponse r = row.traced() == null ? null : row.traced().response();
			if (r != null) {
				in += r.usage().inputTokens();
				out += r.usage().outputTokens();
				cost = cost.add(r.usage().costUsd());
			}
			if (row.score().verdict() != Verdict.MANUAL) {
				int[] c = byType.computeIfAbsent(row.q().type(), t -> new int[2]);
				c[1]++;
				if (row.score().verdict() == Verdict.PASS) {
					c[0]++;
				}
			}
			sb.append("| ").append(row.q().id()).append(" | ").append(row.q().type().name().toLowerCase()).append(" | ")
				.append(row.score().verdict()).append(" | ")
				.append(r == null ? "ERROR" : r.status() + (r.reason() == null ? "" : " (" + r.reason() + ")")).append(" | ")
				.append(r == null ? "-" : r.usage().costUsd().toPlainString()).append(" | ")
				.append(cell(row.score().detail())).append(" | ")
				.append(row.score().warning() == null ? "" : cell(row.score().warning())).append(" |\n");
		}

		sb.append("\n## Answers\n");
		for (Row row : rows) {
			sb.append("\n### ").append(row.q().id()).append(". ").append(row.q().question()).append(" (")
				.append(row.score().verdict()).append(")\n\n");
			if (row.score().verdict() != Verdict.PASS) {
				sb.append("- Expected: ").append(row.q().expected()).append("\n- Source: ").append(row.q().sourceNote())
					.append("\n");
			}
			if (row.traced() == null) {
				sb.append("- Error: ").append(row.error()).append("\n");
				continue;
			}
			TutorResponse r = row.traced().response();
			sb.append("- Answer: ").append(cell(clip(r.answer()))).append("\n");
			for (TutorResponse.Citation c : r.citations()) {
				sb.append("  - [").append(c.n()).append("] ").append(c.contextHeader()).append("\n");
			}
			if (row.score().verdict() == Verdict.FAIL) {
				List<String> raw = row.traced().rawReplies();
				sb.append("- Raw model replies: ").append(raw.isEmpty() ? "(no model call)" : "").append("\n");
				for (int i = 0; i < raw.size(); i++) {
					sb.append("  - call ").append(i + 1).append(": ").append(cell(clip(raw.get(i)))).append("\n");
				}
			}
		}

		int passed = byType.values().stream().mapToInt(c -> c[0]).sum();
		int scored = byType.values().stream().mapToInt(c -> c[1]).sum();
		long manual = rows.stream().filter(r -> r.score().verdict() == Verdict.MANUAL).count();
		long warnings = rows.stream().filter(r -> r.score().warning() != null).count();
		sb.append("\n## Summary\n\n");
		sb.append("- Passed: ").append(passed).append(" of ").append(scored).append(" scored")
			.append(scored == 0 ? "" : String.format(" (%.0f%%)", 100.0 * passed / scored))
			.append("; ").append(manual).append(" for manual review\n");
		sb.append("- Pass rate by type:");
		byType.forEach((t, c) -> sb.append(" ").append(t.name().toLowerCase()).append(" ").append(c[0]).append("/")
			.append(c[1]).append(";"));
		sb.setLength(sb.length() - 1);
		sb.append("\n- Warnings (not failures): ").append(warnings);
		sb.append("\n- Tokens: ").append(in).append(" input + ").append(out).append(" output = ").append(in + out)
			.append("\n- Cost: $").append(cost.toPlainString()).append("\n");
		return sb.toString();
	}

	private void write(String report) {
		try {
			Files.createDirectories(reportsDir);
			Path file = reportsDir.resolve(
					setName + "-" + LocalDateTime.now().format(DateTimeFormatter.ofPattern("yyyyMMdd-HHmmss")) + ".md");
			Files.writeString(file, report, StandardCharsets.UTF_8);
			System.out.println("Report written to " + file.toAbsolutePath());
		}
		catch (IOException e) {
			throw new UncheckedIOException(e);
		}
	}

	private static String clip(String s) {
		if (s == null) {
			return "";
		}
		String t = s.replaceAll("\\s+", " ").strip();
		return t.length() <= ANSWER_CHARS ? t : t.substring(0, ANSWER_CHARS) + "…";
	}

	private static String cell(String s) {
		return s == null ? "" : s.replace("|", "\\|");
	}

}
