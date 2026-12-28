package com.praxis.lab.tutor;

import java.util.Arrays;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;

/**
 * Detects a model reply that repeats the system prompt: any run of {@value #RUN} consecutive words from the prompt's
 * rules (case, punctuation and spacing ignored). The example answer at the end of the prompt is excluded, because
 * a correct answer may legitimately read like it.
 */
public final class PromptLeakGuard {

	static final int RUN = 8;
	private static final Set<String> RUNS = runs(rulesPart(TutorPrompt.SYSTEM) + "\n" + TutorPrompt.CITATION_REMINDER
			+ "\n" + TutorPrompt.ARITHMETIC_REMINDER + "\n" + TutorPrompt.SENTENCE_REMINDER);

	private PromptLeakGuard() {
	}

	public static boolean leaks(String reply) {
		if (reply == null) {
			return false;
		}
		List<String> w = words(reply);
		for (int i = 0; i + RUN <= w.size(); i++) {
			if (RUNS.contains(String.join(" ", w.subList(i, i + RUN)))) {
				return true;
			}
		}
		return false;
	}

	static String rulesPart(String system) {
		int example = system.indexOf("Example of a correct answer");
		return example < 0 ? system : system.substring(0, example);
	}

	private static Set<String> runs(String text) {
		List<String> w = words(text);
		Set<String> out = new HashSet<>();
		for (int i = 0; i + RUN <= w.size(); i++) {
			out.add(String.join(" ", w.subList(i, i + RUN)));
		}
		return out;
	}

	private static List<String> words(String text) {
		return Arrays.stream(text.toLowerCase(Locale.ROOT).replace('\u2019', '\'').split("[^\\p{L}\\p{N}_']+"))
			.filter(x -> !x.isEmpty())
			.toList();
	}

}
