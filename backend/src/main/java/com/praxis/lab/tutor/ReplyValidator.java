package com.praxis.lab.tutor;

import java.util.Set;
import java.util.TreeSet;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/** Decides whether a model reply may be returned: it must cite at least one passage and only passages it was given. */
public final class ReplyValidator {

	public enum Problem {
		NONE, EMPTY, NOT_IN_BASE, NO_CITATIONS, UNKNOWN_CITATION
	}

	public record Result(Problem problem, Set<Integer> cited) {

		public boolean valid() {
			return problem == Problem.NONE;
		}

	}

	/** [1], [2, 3], [1-3], [1][2]. */
	private static final Pattern CITATION = Pattern.compile("\\[(\\s*\\d{1,3}(?:\\s*(?:,|;|-|–)\\s*\\d{1,3})*\\s*)\\]");
	private static final Pattern RANGE = Pattern.compile("(\\d{1,3})\\s*[-–]\\s*(\\d{1,3})");

	private ReplyValidator() {
	}

	/** Words in the reply with citations left out; a word has at least one letter or digit. */
	public static int wordCount(String reply) {
		if (reply == null) {
			return 0;
		}
		String text = CITATION.matcher(reply).replaceAll(" ").strip();
		return (int) java.util.Arrays.stream(text.split("\\s+"))
			.filter(w -> w.chars().anyMatch(Character::isLetterOrDigit))
			.count();
	}

	public static Result validate(String reply, int passageCount) {
		if (reply == null || reply.isBlank()) {
			return new Result(Problem.EMPTY, Set.of());
		}
		if (reply.contains(TutorPrompt.NOT_IN_BASE)) {
			return new Result(Problem.NOT_IN_BASE, Set.of());
		}
		Set<Integer> cited = new TreeSet<>();
		Matcher m = CITATION.matcher(reply);
		while (m.find()) {
			for (String part : m.group(1).split("[,;]")) {
				Matcher r = RANGE.matcher(part);
				if (r.find()) {
					int a = Integer.parseInt(r.group(1));
					int b = Integer.parseInt(r.group(2));
					if (b < a || b - a > 20) {
						return new Result(Problem.UNKNOWN_CITATION, cited);
					}
					for (int i = a; i <= b; i++) {
						cited.add(i);
					}
				}
				else {
					cited.add(Integer.parseInt(part.strip()));
				}
			}
		}
		if (cited.isEmpty()) {
			return new Result(Problem.NO_CITATIONS, cited);
		}
		for (int n : cited) {
			if (n < 1 || n > passageCount) {
				return new Result(Problem.UNKNOWN_CITATION, cited);
			}
		}
		return new Result(Problem.NONE, cited);
	}

}
