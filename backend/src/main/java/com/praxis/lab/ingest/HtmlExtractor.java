package com.praxis.lab.ingest;

import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import org.jsoup.Jsoup;
import org.jsoup.nodes.Document;
import org.jsoup.nodes.Element;
import org.jsoup.nodes.Node;
import org.jsoup.nodes.TextNode;

/** Extracts paragraphs and tables from an (inline XBRL) filing, in document order. */
public final class HtmlExtractor {

	private static final Set<String> BLOCK_TAGS = Set.of("body", "div", "p", "li", "ul", "ol", "h1", "h2", "h3",
			"h4", "h5", "h6", "section", "article", "blockquote", "center", "hr", "dl", "dt", "dd", "pre", "header",
			"footer", "tr", "td", "th");
	private static final Pattern NOISE = Pattern.compile(
			"(?i)^(?:[-–—\\s]*\\d{1,3}[-–—\\s]*|page \\d{1,3}|table of contents)$");

	/** Page number at the start or end of a short line: "22 The Procter & Gamble Company", "Apple Inc. | 38". */
	private static final Pattern PAGE_EDGE = Pattern.compile("^(?:\\d{1,3}[\\s|]+(.+)|(.+?)[\\s|]+\\d{1,3})$");
	/** Footer text names the company or the form. */
	private static final Pattern FOOTER_HINT = Pattern.compile(
			"(?i)(?:\\b(?:inc|co|corp|corporation|company|ltd|plc|llc)\\b\\.?(?:\\s|/|\\||$))|\\bform\\s+10-[kq]\\b");
	/** Words that legitimately precede a number in a heading ("Note 23", "Tier 1", "June 30"). */
	private static final Set<String> NUMBERED_HEADING_WORDS = Set.of("note", "notes", "item", "part", "tier", "level",
			"step", "phase", "stage", "table", "exhibit", "schedule", "section", "article", "chapter", "quarter", "q",
			"january", "february", "march", "april", "may", "june", "july", "august", "september", "october",
			"november", "december", "jan", "feb", "mar", "apr", "jun", "jul", "aug", "sep", "sept", "oct", "nov",
			"dec");
	/** Running page headers with no title: "PART II", "Item 8". */
	private static final Pattern BARE_ITEM = Pattern.compile("(?i)^(?:part\\s+(?:iv|i{1,3})|item\\s+\\d{1,2}[a-c]?)\\.?$");
	private static final int HEADING_MAX_CHARS = 200;
	private static final int HEADING_LOOKBACK = 4;

	private HtmlExtractor() {
	}

	public static List<Block> extract(byte[] html) {
		try {
			return extract(Jsoup.parse(new ByteArrayInputStream(html), null, ""));
		}
		catch (IOException e) {
			throw new UncheckedIOException(e);
		}
	}

	public static List<Block> extract(Document doc) {
		doc.select("ix|header").remove();
		doc.select("[style~=(?i)display\\s*:\\s*none]").remove();
		doc.select("script, style, noscript, head, title").remove();
		Walker w = new Walker();
		w.walk(doc.body() != null ? doc.body() : doc);
		w.flush();
		return resolveTableHeadings(w.out);
	}

	/**
	 * Picks each table's heading and units from the paragraphs above it, skipping page footers, bare page numbers
	 * and running "Item N" headers, and stopping at the previous table. Runs after the whole document is read so
	 * that footers repeated on several pages can be recognised.
	 * <p>
	 * Back-to-back tables (nothing but footers or running headers between them) form a run: a table in a run that
	 * lacks its own heading or units inherits them from the previous table, so every table in the run carries the
	 * intro sentence and units line found above the first one.
	 */
	static List<Block> resolveTableHeadings(List<Block> blocks) {
		Map<String, Integer> footerCounts = new HashMap<>();
		for (Block b : blocks) {
			if (b instanceof Block.Paragraph p) {
				String body = footerBody(p.text());
				if (body != null) {
					footerCounts.merge(body, 1, Integer::sum);
				}
			}
		}
		List<Block> out = new ArrayList<>(blocks);
		for (int i = 0; i < out.size(); i++) {
			if (!(out.get(i) instanceof Block.Table t) || t.heading() != null) {
				continue;
			}
			String heading = null;
			String units = t.units();
			Block.Table previousInRun = null;
			int seen = 0;
			for (int j = i - 1; j >= 0 && seen < HEADING_LOOKBACK && heading == null; j--) {
				if (!(out.get(j) instanceof Block.Paragraph p)) {
					if (seen == 0 && out.get(j) instanceof Block.Table prev) {
						previousInRun = prev;
					}
					break;
				}
				String text = p.text();
				if (isPageFooter(text, footerCounts) || BARE_ITEM.matcher(text).matches()) {
					continue;
				}
				seen++;
				if (isProse(text)) {
					continue;
				}
				if (units == null && TableText.unitsIn(text) != null) {
					units = text;
				}
				else if (!text.equals(units)) {
					heading = text;
				}
			}
			if (previousInRun != null) {
				heading = previousInRun.heading();
				units = units != null ? units : previousInRun.units();
			}
			out.set(i, new Block.Table(heading, units, t.rows(), t.page()));
		}
		return out;
	}

	/** Running text rather than a heading: long, or a full sentence of more than 12 words. */
	static boolean isProse(String text) {
		return text.length() > HEADING_MAX_CHARS || (text.endsWith(".") && text.split("\\s+").length > 12);
	}

	/** True for page footers such as "The Procter & Gamble Company 23" and bare page numbers. */
	static boolean isPageFooter(String text, Map<String, Integer> footerCounts) {
		if (NOISE.matcher(text).matches()) {
			return true;
		}
		String body = footerBody(text);
		if (body == null) {
			return false;
		}
		return FOOTER_HINT.matcher(body).find() || footerCounts.getOrDefault(body, 0) >= 2;
	}

	/** The text of a "page number + words" line without the page number, or null if it is not that shape. */
	static String footerBody(String text) {
		if (text.length() > 120) {
			return null;
		}
		Matcher m = PAGE_EDGE.matcher(text.strip());
		if (!m.matches()) {
			return null;
		}
		boolean trailingNumber = m.group(2) != null;
		String body = (trailingNumber ? m.group(2) : m.group(1)).replaceAll("^[\\s|]+|[\\s|]+$", "");
		String[] words = body.split("\\s+");
		if (words.length < 2 || body.chars().noneMatch(Character::isLetter)) {
			return null; // "Note 23", "Tier 1"
		}
		String edgeWord = (trailingNumber ? words[words.length - 1] : words[0]).replaceAll("^\\W+|\\W+$", ""); // keep digits: "10-Q" is not "Q"
		if (NUMBERED_HEADING_WORDS.contains(edgeWord.toLowerCase(java.util.Locale.ROOT))) {
			return null; // "Three Months Ended June 30"
		}
		return body;
	}

	/** Visible text of the cleaned document, for validation. */
	public static String visibleText(List<Block> blocks) {
		StringBuilder sb = new StringBuilder();
		for (Block b : blocks) {
			if (b instanceof Block.Paragraph p) {
				sb.append(p.text()).append('\n');
			}
			else if (b instanceof Block.Table t) {
				t.rows().forEach(r -> sb.append(r).append('\n'));
			}
		}
		return sb.toString();
	}

	private static final class Walker {

		final List<Block> out = new ArrayList<>();
		final StringBuilder buf = new StringBuilder();

		void walk(Node node) {
			for (Node c : node.childNodes()) {
				if (c instanceof TextNode t) {
					buf.append(t.getWholeText());
				}
				else if (c instanceof Element e) {
					String tag = e.normalName();
					if (tag.equals("table")) {
						flush();
						table(e);
					}
					else if (tag.equals("br")) {
						flush();
					}
					else if (BLOCK_TAGS.contains(tag)) {
						flush();
						walk(e);
						flush();
					}
					else {
						walk(e);
					}
				}
			}
		}

		void flush() {
			String text = TextUtil.normalize(buf.toString());
			buf.setLength(0);
			if (!text.isEmpty() && !NOISE.matcher(text).matches()) {
				out.add(new Block.Paragraph(text, null));
			}
		}

		void table(Element e) {
			TableText.Result r = TableText.convert(e);
			if (!r.dataTable()) {
				r.textRows().stream().filter(t -> !t.isEmpty() && !NOISE.matcher(t).matches())
					.forEach(t -> out.add(new Block.Paragraph(t, null)));
				return;
			}
			if (!r.rows().isEmpty()) {
				out.add(new Block.Table(null, r.units(), r.rows(), null)); // heading chosen in resolveTableHeadings
			}
		}

	}

}
