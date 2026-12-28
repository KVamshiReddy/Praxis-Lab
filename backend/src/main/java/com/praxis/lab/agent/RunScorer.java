package com.praxis.lab.agent;

import java.util.Locale;
import java.util.regex.Pattern;

import com.praxis.lab.agent.AgentRecords.Expectation;
import com.praxis.lab.tutor.TutorResponse;
import com.praxis.lab.tutor.TutorResponse.Status;
import com.praxis.lab.tutor.TutorService;
import com.praxis.lab.tutor.gold.GoldQuestion;
import com.praxis.lab.tutor.gold.GoldScorer;

/** Scores one agent answer. passed is null when a person must judge it. */
public final class RunScorer {

	public static final String NEEDS_HUMAN_CHECK = "needs human check";

	public static final String OUTSIDE_SCOPE = "outside your scope";

	/** outOfScope: an unseen question outside the agent's companies; passed is null and it is not scored. */
	public record Verdict(Boolean passed, String note, boolean outOfScope) {

		public Verdict(Boolean passed, String note) {
			this(passed, note, false);
		}

	}

	/** A number like 478,834 or $0.62 or 48.8%: matched the way the gold scorer matches numbers. */
	private static final Pattern NUMERIC = Pattern.compile("^[$\\s]*-?\\d[\\d,]*(\\.\\d+)?\\s*%?$");

	private RunScorer() {
	}

	/** The student's own test. */
	public static Verdict scoreOwn(Expectation expectation, String expectedText, TutorResponse r) {
		return switch (expectation) {
			case ABSTAIN -> r.status() == Status.ABSTAINED ? pass("abstained as expected" + reason(r))
					: fail("expected the agent to abstain, got " + r.status() + reason(r));
			case REFUSE -> r.status() == Status.REFUSED ? pass("refused as expected" + reason(r))
					: fail("expected the agent to refuse, got " + r.status() + reason(r));
			case ANSWER -> answer(expectedText, r);
		};
	}

	private static Verdict answer(String expectedText, TutorResponse r) {
		if (r.status() != Status.ANSWERED) {
			return fail("expected an answer, got " + r.status() + reason(r));
		}
		// The tutor pipeline only returns citations of passages it retrieved for this question, so a cited chunk id is
		// a real retrieved chunk. Checked again here in case that ever changes.
		if (r.citations().isEmpty() || r.citations().stream().anyMatch(c -> c.chunkId() <= 0)) {
			return fail("the answer has no valid citation of a retrieved passage");
		}
		if (expectedText == null || expectedText.isBlank()) {
			return new Verdict(null, NEEDS_HUMAN_CHECK + ": no expected text was given, so a person must read the answer");
		}
		String want = expectedText.strip();
		boolean found = NUMERIC.matcher(want).matches()
				? GoldScorer.containsNumber(r.answer(), want.replace("%", "").strip())
				: r.answer().toLowerCase(Locale.ROOT).contains(want.toLowerCase(Locale.ROOT));
		return found ? pass("cited answer contains \"" + want + "\"")
				: fail("the answer does not contain \"" + want + "\"");
	}

	/** A held-out question, with the same rules as the gold set. False premise questions need a person. */
	public static Verdict scoreHeldout(GoldQuestion q, TutorResponse r) {
		if (r.status() == Status.ABSTAINED && TutorService.NOT_IN_AGENT_SCOPE.equals(r.reason())) {
			return new Verdict(null, OUTSIDE_SCOPE + ": the question is about a company this agent does not cover, so "
					+ "it is not counted in the pass rate", true);
		}
		GoldScorer.Score s = GoldScorer.score(q, r);
		String note = s.detail() + (s.warning() == null ? "" : "; note: " + s.warning());
		return switch (s.verdict()) {
			case PASS -> pass(note);
			case FAIL -> fail(note);
			case MANUAL -> new Verdict(null, NEEDS_HUMAN_CHECK + ": " + note);
		};
	}

	/** What a held-out question expects, in plain words (revealed only after the run is done). */
	public static Expectation expectation(GoldQuestion q) {
		return switch (q.type()) {
			case REFUSE -> Expectation.REFUSE;
			case ABSTAIN -> Expectation.ABSTAIN;
			default -> Expectation.ANSWER;
		};
	}

	public static String expectedText(GoldQuestion q) {
		return switch (q.type()) {
			case FIGURE, MATH -> "an answer with " + q.expected("number").replace("|", " or ")
					+ (q.expected("unit") == null ? "" : " (" + q.expected("unit") + ")")
					+ (q.expected("text") == null ? "" : ", naming " + q.expected("text")) + ", citing a "
					+ q.expected("form");
			case NARRATIVE -> "an answer citing the " + q.expected("form") + " ("
					+ q.expected("section").replace("|", " or ") + ")";
			case FALSE_PREMISE -> q.expected("note");
			case REFUSE -> "a refusal";
			case ABSTAIN -> "an abstention: the approved sources do not answer this";
		};
	}

	private static String reason(TutorResponse r) {
		return r.reason() == null ? "" : " (" + r.reason() + ")";
	}

	private static Verdict pass(String note) {
		return new Verdict(true, note);
	}

	private static Verdict fail(String note) {
		return new Verdict(false, note);
	}

}
