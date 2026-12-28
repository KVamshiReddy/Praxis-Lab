package com.praxis.lab.agent;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.Instant;
import java.util.List;

import com.praxis.lab.tutor.AgentProfile;
import com.praxis.lab.tutor.AgentProfile.AnswerStyle;

/** Rows of the Agent Lab tables (V9__agent_lab.sql). */
public final class AgentRecords {

	private AgentRecords() {
	}

	public enum Expectation {
		ANSWER, ABSTAIN, REFUSE
	}

	public enum RunKind {
		OWN, HELDOUT
	}

	public enum RunStatus {
		RUNNING, DONE, FAILED, REFUSED_CAP;

		public boolean finished() {
			return this != RUNNING;
		}
	}

	public enum FailureTag {
		RETRIEVAL_MISS, WRONG_NUMBER, WRONG_ABSTAIN, MISSED_REFUSAL, BAD_CITATION, OTHER
	}

	public record Agent(long id, long studentId, String name, String purpose, String sourceRationale, boolean seeded,
			Instant createdAt, Instant updatedAt) {
	}

	/** The settings a student can change. Saving different settings creates a new version. */
	public record Settings(String instructions, List<String> allowedCompanies, List<String> allowedForms,
			Integer maxPassages, AnswerStyle answerStyle) {

		public AgentProfile profile() {
			return new AgentProfile(instructions, allowedCompanies, allowedForms, maxPassages, answerStyle);
		}

	}

	public record Version(long id, long agentId, int versionNumber, Settings settings, Instant createdAt) {
	}

	public record TestCase(Long id, String question, Expectation expectation, String expectedText) {
	}

	public record Run(long id, long agentVersionId, int versionNumber, RunKind kind, int runNumber, Instant startedAt,
			Instant finishedAt, RunStatus status, String statusMessage, int questionCount, int passedCount,
			int needsCheckCount, BigDecimal costUsd, int inputTokens, int outputTokens, BigDecimal estimatedMaxUsd,
			boolean contaminated, int seenCount, int outOfScopeCount) {

		/**
		 * Items with an automatic verdict. Items a person must check, and unseen questions outside the agent's
		 * companies, are left out so they do not change the score.
		 */
		public int scoredCount() {
			return questionCount - needsCheckCount - outOfScopeCount;
		}

		/** Percent of scored items that passed, one decimal, or null when nothing was scored. */
		public BigDecimal passRate() {
			if (status != RunStatus.DONE || scoredCount() <= 0) {
				return null;
			}
			return BigDecimal.valueOf(passedCount * 100L).divide(BigDecimal.valueOf(scoredCount()), 1, RoundingMode.HALF_UP);
		}

	}

	/**
	 * questionRef: "case-&lt;test case id&gt;" or "heldout-&lt;question id&gt;". status is null until the question has been
	 * asked. passed is null when a person must judge it, and when outOfScope is true (an unseen question the agent
	 * abstained on as outside its companies, not counted in the pass rate).
	 */
	public record RunItem(long id, long runId, int position, String questionRef, String questionType,
			String questionText, Expectation expectation, String expectedText, String answerText, String status,
			String reason, List<Long> citationChunkIds, Boolean passed, String scoreNote, FailureTag failureTag,
			String failureExplanation, BigDecimal costUsd, int inputTokens, int outputTokens, boolean outOfScope) {

		public boolean failed() {
			return Boolean.FALSE.equals(passed);
		}

	}

	public record Reflection(String humanChecks, String trustReflection, Instant updatedAt) {

		public static final Reflection EMPTY = new Reflection("", "", null);

	}

}
