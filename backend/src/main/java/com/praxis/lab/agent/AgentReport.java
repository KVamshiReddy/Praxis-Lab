package com.praxis.lab.agent;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;

import com.praxis.lab.agent.AgentRecords.FailureTag;
import com.praxis.lab.agent.AgentRecords.Reflection;
import com.praxis.lab.agent.AgentRecords.RunKind;
import com.praxis.lab.agent.AgentRecords.Settings;
import com.praxis.lab.agent.AgentRunService.RunLine;

/**
 * The professor's record of one agent. Flags are hints for a person to read, never grades; the rubric is a static
 * reference and nothing here is graded automatically.
 */
public record AgentReport(long agentId, String agentName, boolean seeded, long studentId, String studentName,
		String purpose, String sourceRationale, List<VersionLine> versions, List<RunLine> runs, Scores scores,
		boolean contaminated, List<FailureLine> failures, Reflection reflection, Cost cost, List<Flag> flags,
		Rubric rubric, List<String> warnings) {

	public static final String NOT_WRITTEN = "not written";

	/** changes: what differs from the previous version, in plain words (empty for version 1). */
	public record VersionLine(int versionNumber, Instant createdAt, Settings settings, List<String> changes,
			BigDecimal latestOwnPassRate, BigDecimal latestHeldoutPassRate) {
	}

	/**
	 * Latest DONE run of each kind, side by side. heldoutOutsideScope: unseen questions in that run outside the agent's
	 * companies, left out of its pass rate.
	 */
	public record Scores(BigDecimal ownPassRate, Integer ownVersion, BigDecimal heldoutPassRate, Integer heldoutVersion,
			BigDecimal gapPoints, Integer heldoutOutsideScope) {
	}

	public record FailureLine(long runId, int versionNumber, RunKind kind, long itemId, String question,
			String answer, String status, String scoreNote, FailureTag failureTag, String explanation) {
	}

	/** runsUsd: the agent's runs. One-off "try a question" calls are in the student's total, not per agent. */
	public record Cost(BigDecimal runsUsd, BigDecimal studentTotalUsd, BigDecimal studentCapUsd) {
	}

	public record Flag(String kind, String message, String explanation, boolean hintOnly) {
	}

	public record RubricItem(String criterion, int weightPercent, String lookFor) {
	}

	public record Rubric(List<RubricItem> items, String note) {
	}

	/** The default rubric weights. Static text for the professor; the report does not grade. */
	public static final Rubric DEFAULT_RUBRIC = new Rubric(List.of(
			new RubricItem("Setup and sources", 25, "A clear job for the agent and sources that fit it, with reasons."),
			new RubricItem("Test design and honest reporting", 25,
					"Tests that cover answers, abstentions and refusals, with expected text where possible, and "
							+ "scores reported as they are."),
			new RubricItem("Failure analysis", 30, "Each failure tagged and explained in the student's own words."),
			new RubricItem("Iteration", 10, "Changes between versions that respond to what failed."),
			new RubricItem("Trust reflection", 10,
					"What a person must still check, and when the agent can or cannot be trusted.")),
			"Reference only. Nothing in this report is graded automatically. A person decides the grade.");

}
