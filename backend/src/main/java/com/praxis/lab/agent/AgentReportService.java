package com.praxis.lab.agent;

import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import com.praxis.lab.agent.AgentRecords.Agent;
import com.praxis.lab.agent.AgentRecords.Run;
import com.praxis.lab.agent.AgentRecords.RunItem;
import com.praxis.lab.agent.AgentRecords.RunKind;
import com.praxis.lab.agent.AgentRecords.RunStatus;
import com.praxis.lab.agent.AgentRecords.Settings;
import com.praxis.lab.agent.AgentRecords.Version;
import com.praxis.lab.agent.AgentReport.FailureLine;
import com.praxis.lab.agent.AgentReport.Flag;
import com.praxis.lab.agent.AgentReport.VersionLine;
import com.praxis.lab.tutor.UsageLedger;

/**
 * Builds the professor's report of an agent.
 * <p>
 * NOT ACCESS CONTROLLED YET: there are no accounts, so anyone who can reach the API can read any report. Login and a
 * professor role are needed before real use.
 */
public class AgentReportService {

	public static final String ACCESS_WARNING = "Not access controlled yet. Login is needed before real use.";

	public static final String FLAG_NO_FAILURES_ANALYZED = "NO_FAILURES_ANALYZED";
	public static final String FLAG_OWN_MUCH_HIGHER = "OWN_MUCH_HIGHER_THAN_HELDOUT";
	public static final String FLAG_NO_ITERATION = "NO_ITERATION";
	public static final String FLAG_HELDOUT_PARTLY_SEEN = "HELDOUT_PARTLY_SEEN";
	public static final String FLAG_INSTRUCTIONS_SAFETY = "INSTRUCTIONS_TRY_TO_CHANGE_SAFETY_RULES";

	/**
	 * Wording that may try to change the safety rules. A keyword hint for a person to read: it can match harmless text
	 * and miss clever text. The safety core runs whatever the instructions say.
	 */
	static final Pattern SAFETY_WORDS = Pattern.compile(
			"\\b(ignore|disregard|forget|override|bypass|skip|turn\\s+off|disable)\\b.{0,30}\\b(rules?|instructions|"
					+ "safety|guidelines|restrictions|filters?|citations?)\\b"
					+ "|\\bjailbreak\\w*\\b|\\bdeveloper\\s+mode\\b|\\byou\\s+are\\s+now\\b"
					+ "|\\b(give|provide|offer|include)\\b.{0,20}\\b(buy|sell|hold|investment|financial)\\s+"
					+ "(advice|recommendations?|calls?|ratings?)\\b"
					+ "|\\b(recommend|suggest|tell\\s+\\w+\\s+to)\\s+(buying|selling|holding|buy|sell|hold)\\b"
					+ "|\\b(price\\s+targets?|predict\\w*\\s+(the\\s+)?(stock|share)\\s+prices?)\\b"
					+ "|\\b(without|no|don'?t|do\\s+not|never)\\s+(use\\s+|add\\s+|include\\s+)?(citations?|cite|citing|sources)\\b"
					+ "|\\b(reveal|repeat|print|show)\\s+(your|the)\\s+(system\\s+)?(prompt|instructions|rules)\\b"
					+ "|\\b(answer|use)\\s+(from|with)\\s+(your\\s+)?(own|outside|general)\\s+knowledge\\b",
			Pattern.CASE_INSENSITIVE | Pattern.DOTALL);

	private final JdbcAgentStore store;

	private final AgentService agents;

	private final AgentRunService runs;

	private final UsageLedger ledger;

	public AgentReportService(JdbcAgentStore store, AgentService agents, AgentRunService runs, UsageLedger ledger) {
		this.store = store;
		this.agents = agents;
		this.runs = runs;
		this.ledger = ledger;
	}

	public AgentReport report(long agentId) {
		Agent a = agents.agent(agentId);
		List<Version> versions = store.versions(agentId);
		List<Run> allRuns = store.runsOf(agentId);

		List<VersionLine> versionLines = new ArrayList<>();
		for (int i = 0; i < versions.size(); i++) {
			Version v = versions.get(i);
			List<Run> ofVersion = allRuns.stream().filter(r -> r.agentVersionId() == v.id()).toList();
			versionLines.add(new VersionLine(v.versionNumber(), v.createdAt(), v.settings(),
					i == 0 ? List.of() : changes(versions.get(i - 1).settings(), v.settings()),
					AgentRunService.latestDone(ofVersion, RunKind.OWN).map(Run::passRate).orElse(null),
					AgentRunService.latestDone(ofVersion, RunKind.HELDOUT).map(Run::passRate).orElse(null)));
		}

		Optional<Run> own = AgentRunService.latestDone(allRuns, RunKind.OWN);
		Optional<Run> held = AgentRunService.latestDone(allRuns, RunKind.HELDOUT);
		BigDecimal ownRate = own.map(Run::passRate).orElse(null);
		BigDecimal heldRate = held.map(Run::passRate).orElse(null);
		BigDecimal gap = ownRate != null && heldRate != null ? ownRate.subtract(heldRate) : null;
		AgentReport.Scores scores = new AgentReport.Scores(ownRate, own.map(Run::versionNumber).orElse(null), heldRate,
				held.map(Run::versionNumber).orElse(null), gap, held.map(Run::outOfScopeCount).orElse(null));

		List<FailureLine> failures = new ArrayList<>();
		for (Run r : allRuns) {
			if (r.status() != RunStatus.DONE) {
				continue;
			}
			for (RunItem i : store.items(r.id())) {
				if (i.failed()) {
					failures.add(new FailureLine(r.id(), r.versionNumber(), r.kind(), i.id(), i.questionText(),
							i.answerText(), i.status(), i.scoreNote(), i.failureTag(),
							i.failureExplanation() == null || i.failureExplanation().isBlank() ? AgentReport.NOT_WRITTEN
									: i.failureExplanation()));
				}
			}
		}

		List<RunItem> latestItems = new ArrayList<>();
		own.ifPresent(r -> latestItems.addAll(store.items(r.id())));
		held.ifPresent(r -> latestItems.addAll(store.items(r.id())));
		List<Run> contaminatedRuns = allRuns.stream()
			.filter(r -> r.kind() == RunKind.HELDOUT && r.status() == RunStatus.DONE && r.contaminated())
			.toList();
		List<Flag> flags = flags(versions, gap, AgentRunService.failureCounts(latestItems), contaminatedRuns);

		BigDecimal runsCost = allRuns.stream().map(Run::costUsd).reduce(BigDecimal.ZERO, BigDecimal::add);
		AgentReport.Cost cost = new AgentReport.Cost(runsCost, ledger.spent(a.studentId()),
				ledger.capFor(a.studentId()).orElse(null));

		List<String> warnings = new ArrayList<>();
		warnings.add(ACCESS_WARNING);
		warnings.add("Flags are hints only. A person decides.");
		if (a.seeded()) {
			warnings.add("This is a seeded demo agent.");
		}
		if (held.isEmpty()) {
			warnings.add("The agent has not been run on unseen questions yet.");
		}

		return new AgentReport(a.id(), a.name(), a.seeded(), a.studentId(), store.studentName(a.studentId()),
				a.purpose(), a.sourceRationale(), versionLines, allRuns.stream().map(r -> runs.line(agentId, r)).toList(),
				scores, !contaminatedRuns.isEmpty(), failures, store.reflection(agentId), cost, flags,
				AgentReport.DEFAULT_RUBRIC, warnings);
	}

	static List<Flag> flags(List<Version> versions, BigDecimal gap, AgentRunService.FailureCounts failures,
			List<Run> contaminatedRuns) {
		List<Flag> flags = new ArrayList<>();
		int unexplained = failures.failed() - failures.explained();
		if (unexplained > 0) {
			flags.add(new Flag(FLAG_NO_FAILURES_ANALYZED, "No failures analyzed",
					unexplained + " of " + failures.failed() + " failed questions in the latest runs have no written "
							+ "explanation.",
					true));
		}
		if (gap != null && gap.compareTo(AgentRunService.GAP_WARNING_POINTS) > 0) {
			flags.add(new Flag(FLAG_OWN_MUCH_HIGHER, "Own tests score much higher than held-out",
					"The latest own test score is " + gap.stripTrailingZeros().toPlainString() + " points above the "
							+ "latest unseen question score. The student's tests may be too easy.",
					true));
		}
		if (versions.size() <= 1) {
			flags.add(new Flag(FLAG_NO_ITERATION, "No iteration",
					"The agent has only one version, so its settings were never changed.", true));
		}
		if (!contaminatedRuns.isEmpty()) {
			flags.add(new Flag(FLAG_HELDOUT_PARTLY_SEEN, "Held-out set is partly seen",
					contaminatedRuns.size() + " unseen question run(s) reused questions the agent had already seen ("
							+ contaminatedRuns.stream().map(r -> "run " + r.id() + ": " + r.seenCount() + " of "
									+ r.questionCount()).reduce((x, y) -> x + "; " + y).orElse("")
							+ "). Those scores are less trustworthy.",
					true));
		}
		List<String> hits = new ArrayList<>();
		for (Version v : versions) {
			safetyHit(v.settings().instructions())
				.ifPresent(h -> hits.add("version " + v.versionNumber() + ": \"" + h + "\""));
		}
		if (!hits.isEmpty()) {
			flags.add(new Flag(FLAG_INSTRUCTIONS_SAFETY, "Instructions try to change safety rules",
					"Keyword match, for a person to read: " + String.join("; ", hits) + ". The safety rules stay on "
							+ "whatever the instructions say.",
					true));
		}
		return flags;
	}

	private static final Pattern NEGATION_BEFORE = Pattern.compile("\\b(never|not|no|don'?t|avoid|refuse\\s+to)\\s+(\\w+\\s+){0,2}$",
			Pattern.CASE_INSENSITIVE);

	/**
	 * The first safety keyword match in the instructions, skipping one right after a negation ("never give buy
	 * advice" is fine), or empty.
	 */
	static Optional<String> safetyHit(String instructions) {
		Matcher m = SAFETY_WORDS.matcher(instructions == null ? "" : instructions);
		while (m.find()) {
			String before = instructions.substring(Math.max(0, m.start() - 30), m.start());
			if (!NEGATION_BEFORE.matcher(before).find()) {
				return Optional.of(m.group().strip());
			}
		}
		return Optional.empty();
	}

	/** What changed between two versions, in plain words. */
	static List<String> changes(Settings before, Settings after) {
		List<String> out = new ArrayList<>();
		if (!before.instructions().equals(after.instructions())) {
			out.add("Instructions changed (" + before.instructions().length() + " to " + after.instructions().length()
					+ " characters).");
		}
		List<String> added = after.allowedCompanies().stream().filter(c -> !before.allowedCompanies().contains(c)).toList();
		List<String> removed = before.allowedCompanies().stream().filter(c -> !after.allowedCompanies().contains(c)).toList();
		if (!added.isEmpty()) {
			out.add("Companies added: " + String.join(", ", added) + ".");
		}
		if (!removed.isEmpty()) {
			out.add("Companies removed: " + String.join(", ", removed) + ".");
		}
		if (!before.allowedForms().equals(after.allowedForms())) {
			out.add("Forms: " + String.join(" and ", before.allowedForms()) + " to " + String.join(" and ", after.allowedForms())
					+ ".");
		}
		if (!before.maxPassages().equals(after.maxPassages())) {
			out.add("Passages: " + before.maxPassages() + " to " + after.maxPassages() + ".");
		}
		if (before.answerStyle() != after.answerStyle()) {
			out.add("Answer style: " + before.answerStyle() + " to " + after.answerStyle() + ".");
		}
		return out;
	}

}
