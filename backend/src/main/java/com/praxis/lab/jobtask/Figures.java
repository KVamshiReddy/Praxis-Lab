package com.praxis.lab.jobtask;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.ArrayList;
import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/** Comparing a student's value with an expected figure or a passage, ignoring commas and "$". */
final class Figures {

	private static final Pattern NUMBER = Pattern
		.compile("(?<![\\d.,])(?:\\d{1,3}(?:,\\d{3})+|\\d+)(?:\\.\\d+)?(?![\\d,]*\\d)");

	private static final Pattern SCALED = Pattern.compile("(?i)(?<![\\d.,])(\\d+(?:\\.\\d+)?)\\s*(billion|bn|trillion)\\b");

	private static final Pattern YEAR = Pattern.compile("(19|20)\\d{2}");

	private Figures() {
	}

	/** Every number in the text: "$1,234.5" gives 1234.5. */
	static List<BigDecimal> numbers(String text) {
		List<BigDecimal> out = new ArrayList<>();
		if (text == null) {
			return out;
		}
		Matcher m = NUMBER.matcher(text);
		while (m.find()) {
			out.add(new BigDecimal(m.group().replace(",", "")));
		}
		return out;
	}

	/** The numbers that state a figure: plain years such as 2026 are left out. */
	static List<BigDecimal> figures(String text) {
		return numbers(text).stream().filter(n -> !(n.scale() <= 0 && YEAR.matcher(n.toPlainString()).matches())).toList();
	}

	/**
	 * True if the value states the expected figure.
	 * <ul>
	 * <li>million: the exact figure, or billions/trillions at the precision shown with at least two significant
	 * digits ("$331.8 billion" for 331,839).</li>
	 * <li>usd: the exact amount ("$17.95").</li>
	 * <li>percent: equal at the coarser of the two precisions ("33%", "33.0%" and "33.01%" for 33.01).</li>
	 * </ul>
	 */
	static boolean matches(String value, String expected, String unit) {
		if (value == null || value.isBlank()) {
			return false;
		}
		BigDecimal want = new BigDecimal(expected.replaceAll("[,$\\s]", ""));
		if ("percent".equals(unit)) {
			for (BigDecimal got : figures(value)) {
				int scale = Math.min(Math.max(got.scale(), 0), Math.max(want.scale(), 0));
				if (got.setScale(scale, RoundingMode.HALF_UP).compareTo(want.setScale(scale, RoundingMode.HALF_UP)) == 0) {
					return true;
				}
			}
			return false;
		}
		for (BigDecimal got : figures(value)) {
			if (got.compareTo(want) == 0) {
				return true;
			}
		}
		return "million".equals(unit) && scaledMatch(value, want);
	}

	private static boolean scaledMatch(String value, BigDecimal millions) {
		Matcher m = SCALED.matcher(value.replace("$", ""));
		while (m.find()) {
			BigDecimal shown = new BigDecimal(m.group(1));
			if (shown.unscaledValue().abs().toString().replaceFirst("^0+", "").length() < 2) {
				continue;
			}
			int places = m.group(2).equalsIgnoreCase("trillion") ? 6 : 3;
			BigDecimal inUnit = millions.movePointLeft(places).setScale(Math.max(shown.scale(), 0), RoundingMode.HALF_UP);
			if (inUnit.compareTo(shown) == 0) {
				return true;
			}
		}
		return false;
	}

	/**
	 * The figures worth looking up in a passage: plain years and whole numbers under 100 (a day such as "June 30",
	 * a count) are left out, since a passage holds them by chance.
	 */
	static List<BigDecimal> significant(String text) {
		return figures(text).stream()
			.filter(n -> n.stripTrailingZeros().scale() > 0 || n.compareTo(BigDecimal.valueOf(100)) >= 0)
			.toList();
	}

	/** True if a significant figure in the value appears in the passage (exactly, or in billions at the precision shown). */
	static boolean appearsIn(String value, String passage) {
		List<BigDecimal> wanted = significant(value);
		if (wanted.isEmpty()) {
			return false;
		}
		for (BigDecimal p : figures(passage)) {
			if (wanted.stream().anyMatch(v -> v.compareTo(p) == 0) || scaledMatch(value, p)) {
				return true;
			}
		}
		return false;
	}

}
