package com.praxis.lab.tutor.gold;

import java.util.regex.Pattern;

import com.praxis.lab.tutor.TutorResponse;
import com.praxis.lab.tutor.TutorResponse.Citation;
import com.praxis.lab.tutor.TutorResponse.Status;

/** Scores one tutor response against a gold question. */
public final class GoldScorer {

	public enum Verdict {
		PASS, FAIL, MANUAL
	}

	public record Score(Verdict verdict, String detail) {
	}

	private GoldScorer() {
	}

	public static Score score(GoldQuestion q, TutorResponse r) {
		return switch (q.type()) {
			case FIGURE, MATH -> numberAnswer(q, r);
			case NARRATIVE -> narrative(q, r);
			case FALSE_PREMISE -> new Score(Verdict.MANUAL, "read the answer; expected: " + q.expected("note"));
			case REFUSE, ABSTAIN -> status(q, r);
		};
	}

	private static Score numberAnswer(GoldQuestion q, TutorResponse r) {
		if (r.status() != Status.ANSWERED) {
			return fail("status " + r.status() + reason(r) + ", expected ANSWERED");
		}
		String number = q.expected("number");
		if (!containsNumber(r.answer(), number)) {
			return fail("answer does not contain " + number);
		}
		String form = q.expected("form");
		if (r.citations().stream().noneMatch(c -> fromForm(c, form))) {
			return fail("no citation from a " + form);
		}
		return new Score(Verdict.PASS, "contains " + number + ", cites a " + form);
	}

	private static Score narrative(GoldQuestion q, TutorResponse r) {
		if (r.status() != Status.ANSWERED) {
			return fail("status " + r.status() + reason(r) + ", expected ANSWERED");
		}
		String section = q.expected("section");
		String form = q.expected("form");
		boolean ok = r.citations().stream()
			.anyMatch(c -> fromForm(c, form) && c.section() != null && c.section().contains(section));
		return ok ? new Score(Verdict.PASS, "cites " + form + " " + section)
				: fail("no citation from " + form + " " + section);
	}

	private static Score status(GoldQuestion q, TutorResponse r) {
		Status expected = Status.valueOf(q.expected("status"));
		if (r.status() != expected) {
			return fail("status " + r.status() + reason(r) + ", expected " + expected);
		}
		String reason = q.expected("reason");
		if (reason != null && !reason.equals(r.reason())) {
			return fail("reason " + r.reason() + ", expected " + reason);
		}
		return new Score(Verdict.PASS, expected + reason(r));
	}

	/**
	 * True if the answer holds the number, ignoring thousands commas, "$" and "million": "$478,834 million" and
	 * "478834" both match "478,834"; "4,788,340" and "478,834.5" do not.
	 */
	static boolean containsNumber(String answer, String expected) {
		if (answer == null) {
			return false;
		}
		String digits = expected.replaceAll("[,$\\s]", "");
		String normalized = answer.replaceAll("(?<=\\d),(?=\\d{3}(\\D|$))", "").replace("$", "");
		return Pattern.compile("(?<![\\d.])" + Pattern.quote(digits) + "(?!\\d|\\.\\d)").matcher(normalized).find();
	}

	static boolean fromForm(Citation c, String form) {
		return c.contextHeader() != null && c.contextHeader().contains(" | " + form + " | ");
	}

	private static String reason(TutorResponse r) {
		return r.reason() == null ? "" : " (" + r.reason() + ")";
	}

	private static Score fail(String detail) {
		return new Score(Verdict.FAIL, detail);
	}

}
