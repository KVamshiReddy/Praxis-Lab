package com.praxis.lab.ingest;

import java.util.regex.Pattern;

final class TextUtil {

	private static final Pattern SPACES = Pattern.compile("[\\s\\u00a0\\u2007\\u2009\\u200a\\u202f\\u200b\\ufeff]+");

	private TextUtil() {
	}

	static String normalize(String s) {
		return s == null ? "" : SPACES.matcher(s).replaceAll(" ").strip();
	}

	/** Rough token estimate: about four characters per token. */
	static int estimateTokens(String s) {
		return tokensForChars(s.length());
	}

	static int tokensForChars(int chars) {
		return Math.max(1, (chars + 3) / 4);
	}

	static int countWords(String s) {
		int n = 0;
		for (String w : SPACES.split(s)) {
			if (w.chars().anyMatch(Character::isLetter)) {
				n++;
			}
		}
		return n;
	}

}
