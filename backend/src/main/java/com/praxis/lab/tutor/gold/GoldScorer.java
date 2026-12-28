package com.praxis.lab.tutor.gold;

import java.util.Arrays;
import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Stream;

import com.praxis.lab.tutor.TutorResponse;
import com.praxis.lab.tutor.TutorResponse.Citation;
import com.praxis.lab.tutor.TutorResponse.Status;

/** Scores one tutor response against a gold question. */
public final class GoldScorer {

	public enum Verdict {
		PASS, FAIL, MANUAL
	}

	/** warning: a note that does not change the verdict (e.g. clustered citations), or null. */
	public record Score(Verdict verdict, String detail, String warning) {

		public Score(Verdict verdict, String detail) {
			this(verdict, detail, null);
		}

	}

	/** More than this many citation numbers in one run at the very end of an answer gets a warning. */
	static final int MAX_TRAILING_CITATIONS = 3;
	private static final Pattern TRAILING_CITATIONS = Pattern.compile("((?:\\[[\\d\\s,;–-]+\\]\\s*)+)[.!]?\\s*$");
	private static final Pattern NUMBER = Pattern.compile("\\d+");

	private GoldScorer() {
	}

	/** Sections accepted for any annual (10-K) narrative question, besides the question's own. */
	static final List<String> ANNUAL_NARRATIVE_SECTIONS = List.of("Item 1 Business", "Item 1A", "Item 7", "Segment");
	/** An answer with fewer words than this, citations left out, is not a full sentence. */
	static final int MIN_SENTENCE_WORDS = 5;
	private static final Pattern PERCENT = Pattern.compile("(-?\\d+(?:\\.\\d+)?)\\s*(%|percent\\b)", Pattern.CASE_INSENSITIVE);
	private static final Pattern CITATION = Pattern.compile("\\[[\\d\\s,;–-]+\\]");

	public static Score score(GoldQuestion q, TutorResponse r) {
		Score s = verdict(q, r);
		if (r.status() != Status.ANSWERED) {
			return s;
		}
		List<String> warnings = Stream.of(trailingCitationWarning(r.answer()), notASentenceWarning(r.answer()))
			.filter(w -> w != null)
			.toList();
		return warnings.isEmpty() ? s : new Score(s.verdict(), s.detail(), String.join("; ", warnings));
	}

	private static Score verdict(GoldQuestion q, TutorResponse r) {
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
		String found = alternatives(number).stream().filter(n -> containsNumber(r.answer(), n)).findFirst().orElse(null);
		if (found == null && "percent".equalsIgnoreCase(q.expected("unit"))) {
			found = roundedPercent(r.answer(), alternatives(number).get(0));
		}
		if (found == null && "million".equalsIgnoreCase(q.expected("unit"))) {
			found = scaledMatch(r.answer(), alternatives(number).get(0));
		}
		if (found == null) {
			return fail("answer does not contain " + number.replace("|", " or "));
		}
		String text = q.expected("text");
		if (text != null && !r.answer().toLowerCase().contains(text.toLowerCase())) {
			return fail("answer does not name " + text);
		}
		String form = q.expected("form");
		if (r.citations().stream().noneMatch(c -> fromForm(c, form))) {
			return fail("no citation from a " + form);
		}
		return new Score(Verdict.PASS, "contains " + found + (text == null ? "" : " and " + text) + ", cites a " + form);
	}

	private static Score narrative(GoldQuestion q, TutorResponse r) {
		if (r.status() != Status.ANSWERED) {
			return fail("status " + r.status() + reason(r) + ", expected ANSWERED");
		}
		String section = q.expected("section");
		String form = q.expected("form");
		List<String> sections = new java.util.ArrayList<>(alternatives(section));
		if ("10-K".equals(form)) {
			sections.addAll(ANNUAL_NARRATIVE_SECTIONS);
		}
		boolean ok = r.citations().stream().anyMatch(c -> fromForm(c, form) && inSection(c, sections));
		String label = form + " " + String.join(" or ", sections.stream().distinct().toList());
		if (!ok) {
			return fail("no citation from " + label);
		}
		// Annual topics (expected form 10-K) must be answered mostly from the 10-K, not the quarterly report.
		if ("10-K".equals(form)) {
			long fromK = r.citations().stream().filter(c -> fromForm(c, form)).count();
			if (fromK * 2 <= r.citations().size()) {
				return fail("only " + fromK + " of " + r.citations().size() + " citations from the 10-K (annual topic)");
			}
			return new Score(Verdict.PASS, "cites " + label + "; " + fromK + " of " + r.citations().size() + " from the 10-K");
		}
		return new Score(Verdict.PASS, "cites " + label);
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
	public static boolean containsNumber(String answer, String expected) {
		if (answer == null) {
			return false;
		}
		String digits = expected.replaceAll("[,$\\s]", "");
		String normalized = answer.replaceAll("(?<=\\d),(?=\\d{3}(\\D|$))", "").replace("$", "");
		return Pattern.compile("(?<![\\d.])" + Pattern.quote(digits) + "(?!\\d|\\.\\d)").matcher(normalized).find();
	}

	private static final Pattern SCALED = Pattern.compile("(?i)(?<![\\d.,])(\\d+(?:\\.\\d+)?)\\s*(billion|trillion)\\b");

	/**
	 * An amount written in billions or trillions that equals the expected millions at the precision shown: "$8.2
	 * billion" for 8,204 million, "$2.56 trillion" for 2,559,320 million. At least two significant digits must be
	 * shown, so "$8 billion" does not count. Returns a description of the match, or null.
	 */
	static String scaledMatch(String answer, String expectedMillions) {
		if (answer == null) {
			return null;
		}
		java.math.BigDecimal expected = new java.math.BigDecimal(expectedMillions.replaceAll("[,$\\s]", ""));
		Matcher m = SCALED.matcher(answer.replace("$", ""));
		while (m.find()) {
			java.math.BigDecimal shown = new java.math.BigDecimal(m.group(1));
			if (shown.unscaledValue().abs().toString().replaceFirst("^0+", "").length() < 2) {
				continue;
			}
			int perUnit = m.group(2).equalsIgnoreCase("billion") ? 3 : 6;
			java.math.BigDecimal inUnit = expected.movePointLeft(perUnit)
				.setScale(Math.max(shown.scale(), 0), java.math.RoundingMode.HALF_UP);
			if (inUnit.compareTo(shown) == 0) {
				return m.group(1) + " " + m.group(2).toLowerCase() + " (" + expectedMillions + " million at the precision shown)";
			}
		}
		return null;
	}

	/**
	 * For a percent question: a percent in the answer that equals the expected value rounded to a whole number
	 * ("18%" for 17.79). Returns a description of the match, or null.
	 */
	static String roundedPercent(String answer, String expected) {
		if (answer == null) {
			return null;
		}
		long want = Math.round(Double.parseDouble(expected.replace(",", "")));
		Matcher m = PERCENT.matcher(answer);
		while (m.find()) {
			double got = Double.parseDouble(m.group(1));
			if (got == Math.rint(got) && Math.round(got) == want) {
				return m.group(1) + "% (" + expected + "% rounded)";
			}
		}
		return null;
	}

	/** Warning text if the answer, without citations, has fewer than {@value #MIN_SENTENCE_WORDS} words. */
	static String notASentenceWarning(String answer) {
		if (answer == null) {
			return null;
		}
		String text = CITATION.matcher(answer).replaceAll(" ").strip();
		long words = Arrays.stream(text.split("\\s+")).filter(w -> w.chars().anyMatch(Character::isLetterOrDigit)).count();
		return words < MIN_SENTENCE_WORDS ? "not a full sentence (" + words + " words)" : null;
	}

	/** A section alternative matches the citation's section or its context header (which carries the note title). */
	static boolean inSection(Citation c, List<String> sections) {
		return sections.stream().anyMatch(sec -> (c.section() != null && c.section().contains(sec))
				|| (c.contextHeader() != null && c.contextHeader().contains(sec)));
	}

	static List<String> alternatives(String value) {
		return Arrays.stream(value.split("\\|")).map(String::strip).filter(v -> !v.isEmpty()).toList();
	}

	/** Warning text if the answer ends with more than {@value #MAX_TRAILING_CITATIONS} citation numbers in a row. */
	static String trailingCitationWarning(String answer) {
		if (answer == null) {
			return null;
		}
		Matcher m = TRAILING_CITATIONS.matcher(answer);
		if (!m.find()) {
			return null;
		}
		long n = NUMBER.matcher(m.group(1)).results().count();
		return n > MAX_TRAILING_CITATIONS ? n + " citations in a row at the end; claims are not cited one by one" : null;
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
