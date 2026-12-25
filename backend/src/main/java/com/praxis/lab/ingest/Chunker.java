package com.praxis.lab.ingest;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.regex.Pattern;

/**
 * Splits labeled blocks into chunks of at most {@value #MAX_TOKENS} estimated tokens (aiming for 800-1,000).
 * Prose chunks overlap by about {@value #OVERLAP_TOKENS} tokens and never cross a section or page boundary.
 * Each table gets its own chunks, headed by its title and units; a table row is never split.
 */
public final class Chunker {

	public static final int MAX_TOKENS = 1000;
	public static final int OVERLAP_TOKENS = 80;
	static final int MAX_UNIT_TOKENS = 400;

	private static final Pattern HEADING_END = Pattern.compile("[.,;:!?)]$");
	private static final Pattern SENTENCE = Pattern.compile("(?<=[.!?])\\s+(?=[A-Z0-9\"“(\\[])");

	/**
	 * subsection: current note ("Note 14 ..."), or null. heading: the table's title, or for prose the nearest
	 * heading-like line at or above the chunk's start (e.g. "CREDIT RISK MANAGEMENT"), or null.
	 * units: the table's units line, null for prose.
	 */
	public record Chunk(int chunkNo, String section, String subsection, String heading, Integer page, String text,
			int tokenEstimate, String units) {
	}

	private record Unit(String text, boolean paragraphStart) {
	}

	private final List<Chunk> out = new ArrayList<>();
	private final List<Unit> units = new ArrayList<>();
	private int newUnits;
	private int chars;
	private String section;
	private String subsection;
	private Integer page;
	private String currentHeading;
	private String chunkHeading;

	private Chunker() {
	}

	public static List<Chunk> chunk(List<Block.Labeled> blocks) {
		Chunker c = new Chunker();
		for (Block.Labeled lb : blocks) {
			Block b = lb.block();
			if (!Objects.equals(lb.section(), c.section) || !Objects.equals(lb.subsection(), c.subsection)
					|| !Objects.equals(b.page(), c.page)) {
				c.flushProse();
				if (!Objects.equals(lb.section(), c.section) || !Objects.equals(lb.subsection(), c.subsection)) {
					c.currentHeading = null;
				}
				c.section = lb.section();
				c.subsection = lb.subsection();
				c.page = b.page();
			}
			if (b instanceof Block.Paragraph p) {
				c.addParagraph(p.text());
			}
			else if (b instanceof Block.Table t) {
				c.flushProse();
				c.addTable(t);
			}
		}
		c.flushProse();
		return c.out;
	}

	private void addParagraph(String text) {
		if (isHeadingLike(text)) {
			currentHeading = text;
		}
		boolean first = true;
		for (String sentence : SENTENCE.split(text)) {
			for (String piece : splitLong(sentence)) {
				addUnit(new Unit(piece, first));
				first = false;
			}
		}
	}

	private void addUnit(Unit u) {
		int sep = units.isEmpty() ? 0 : (u.paragraphStart() ? 2 : 1);
		if (newUnits > 0 && TextUtil.tokensForChars(chars + sep + u.text().length()) > MAX_TOKENS) {
			emitProse(true);
			sep = units.isEmpty() ? 0 : (u.paragraphStart() ? 2 : 1);
		}
		if (newUnits == 0) {
			chunkHeading = currentHeading;
		}
		units.add(u);
		chars += sep + u.text().length();
		newUnits++;
	}

	private void emitProse(boolean carryOverlap) {
		if (newUnits == 0) {
			units.clear();
			chars = 0;
			return;
		}
		String text = join(units);
		out.add(new Chunk(out.size() + 1, section, subsection, chunkHeading, page, text, TextUtil.estimateTokens(text),
				null));
		List<Unit> overlap = new ArrayList<>();
		if (carryOverlap) {
			int tokens = 0;
			for (int i = units.size() - 1; i >= 0; i--) {
				int t = TextUtil.estimateTokens(units.get(i).text());
				if (tokens + t > OVERLAP_TOKENS) {
					break;
				}
				overlap.add(0, units.get(i));
				tokens += t;
			}
			if (overlap.isEmpty()) {
				overlap.add(new Unit(wordTail(units.get(units.size() - 1).text(), OVERLAP_TOKENS * 4), true));
			}
		}
		units.clear();
		units.addAll(overlap);
		chars = join(units).length();
		newUnits = 0;
	}

	private void flushProse() {
		emitProse(false);
	}

	private void addTable(Block.Table t) {
		String fallback = subsection != null ? subsection : (section != null ? section : "untitled");
		String title = "Table: " + (t.heading() != null ? t.heading() : fallback);
		String prefix = t.units() != null ? title + "\n" + t.units() : title;
		String contPrefix = t.units() != null ? title + " (continued)\n" + t.units() : title + " (continued)";
		StringBuilder sb = new StringBuilder(prefix);
		int rows = 0;
		for (String row : t.rows()) {
			if (rows > 0 && TextUtil.tokensForChars(sb.length() + 1 + row.length()) > MAX_TOKENS) {
				emitTable(sb.toString(), t.heading(), t.units());
				sb = new StringBuilder(contPrefix);
				rows = 0;
			}
			sb.append('\n').append(row);
			rows++;
		}
		if (rows > 0) {
			emitTable(sb.toString(), t.heading(), t.units());
		}
	}

	private void emitTable(String text, String heading, String units) {
		out.add(new Chunk(out.size() + 1, section, subsection, heading, page, text, TextUtil.estimateTokens(text),
				units));
	}

	/** A short title-like line: at most 12 words, starts upper-case, no closing punctuation, not a page footer. */
	static boolean isHeadingLike(String text) {
		String t = text.strip();
		if (t.length() < 3 || t.length() > 100 || !Character.isUpperCase(t.charAt(0))
				|| HEADING_END.matcher(t).find() || t.split("\\s+").length > 12) {
			return false;
		}
		return !HtmlExtractor.isPageFooter(t, Map.of());
	}

	private static String join(List<Unit> us) {
		StringBuilder sb = new StringBuilder();
		for (Unit u : us) {
			if (sb.length() > 0) {
				sb.append(u.paragraphStart() ? "\n\n" : " ");
			}
			sb.append(u.text());
		}
		return sb.toString();
	}

	private static List<String> splitLong(String s) {
		int maxChars = MAX_UNIT_TOKENS * 4;
		if (s.length() <= maxChars) {
			return List.of(s);
		}
		List<String> parts = new ArrayList<>();
		int start = 0;
		while (start < s.length()) {
			int end = Math.min(s.length(), start + maxChars);
			if (end < s.length()) {
				int space = s.lastIndexOf(' ', end);
				if (space > start) {
					end = space;
				}
			}
			parts.add(s.substring(start, end).strip());
			start = end;
		}
		parts.removeIf(String::isEmpty);
		return parts;
	}

	private static String wordTail(String s, int maxChars) {
		if (s.length() <= maxChars) {
			return s;
		}
		int from = s.indexOf(' ', s.length() - maxChars);
		return from < 0 ? s.substring(s.length() - maxChars) : s.substring(from + 1);
	}

}
