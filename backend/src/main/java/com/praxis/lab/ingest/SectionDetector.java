package com.praxis.lab.ingest;

import java.util.Locale;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Tracks the current 10-K / 10-Q section from heading paragraphs ("Item 1A. Risk Factors", "PART II", ...).
 * Only short paragraphs that start with a heading count, so cross-references in running text are ignored.
 */
public final class SectionDetector {

	public static final String COVER = "Cover page";
	/** Suffix for sections found by their own headings in filings laid out with a cross-reference index (e.g. JPM). */
	public static final String CROSS_REF = " (via cross-reference index)";

	private static final Pattern ITEM = Pattern.compile(
			"^(?:(?i:part)\\s+(IV|I{1,3})\\s*[.,:\\-–—]?\\s*)?(?i:item)\\s+(\\d{1,2}[A-Ca-c]?)"
					+ "(?:\\s*[.:\\-–—]\\s*|\\s*$|\\s+(?=[A-Z\"“]))(.*)$");
	private static final Pattern PART = Pattern.compile("^(?i:part)\\s+(IV|I{1,3})\\b\\s*[.,:\\-–—]?\\s*(.*)$");
	/** "Note 14 – Segment Information and Geographic Data", "NOTE 5 — DERIVATIVES". Title must start upper-case. */
	private static final Pattern NOTE = Pattern.compile(
			"^(?i:note)\\s+(\\d{1,2})\\s*(?:[.:\\-–—]\\s*|\\s+)(\\p{Lu}.{2,120}?)(?:\\s+\\d{1,3})?$");
	/** A note number on its own line, with the title in the next paragraph (P&G: "NOTE 2" / "SEGMENT INFORMATION"). */
	private static final Pattern BARE_NOTE = Pattern.compile("^(?i:note)\\s+(\\d{1,2})\\.?$");
	/** "1. Basis of Presentation" (P&G 10-Q); accepted only in financial statements and in note-number order. */
	private static final Pattern NUMBERED_NOTE = Pattern.compile("^(\\d{1,2})\\.\\s+(\\p{Lu}[^.]{2,80})$");
	private static final Pattern MDA = Pattern.compile(
			"(?i)^(?:management['’]s discussion and analysis(?: of financial condition and results of operations)?"
					+ "|consolidated financial highlights)(?:\\s*\\(unaudited\\))?\\.?$");
	private static final Pattern FINANCIALS = Pattern.compile(
			"(?i)^(?:consolidated financial statements|notes to consolidated financial statements"
					+ "|report of independent registered public accounting firm|consolidated statements of income"
					+ "|consolidated balance sheets)(?:\\s*\\(unaudited\\))?\\.?$");

	static final Map<String, String> TEN_K = Map.ofEntries(
			Map.entry("1", "Business"), Map.entry("1A", "Risk Factors"),
			Map.entry("1B", "Unresolved Staff Comments"), Map.entry("1C", "Cybersecurity"),
			Map.entry("2", "Properties"), Map.entry("3", "Legal Proceedings"),
			Map.entry("4", "Mine Safety Disclosures"), Map.entry("5", "Market for Common Equity"),
			Map.entry("6", "Reserved"), Map.entry("7", "MD&A"),
			Map.entry("7A", "Market Risk Disclosures"), Map.entry("8", "Financial Statements"),
			Map.entry("9", "Changes in and Disagreements with Accountants"), Map.entry("9A", "Controls and Procedures"),
			Map.entry("9B", "Other Information"), Map.entry("9C", "Foreign Jurisdictions Disclosure"),
			Map.entry("10", "Directors and Corporate Governance"), Map.entry("11", "Executive Compensation"),
			Map.entry("12", "Security Ownership"), Map.entry("13", "Related Transactions"),
			Map.entry("14", "Accountant Fees"), Map.entry("15", "Exhibits"), Map.entry("16", "Form 10-K Summary"));

	static final Map<String, String> TEN_Q_PART_I = Map.of(
			"1", "Financial Statements", "2", "MD&A", "3", "Market Risk Disclosures", "4", "Controls and Procedures");

	static final Map<String, String> TEN_Q_PART_II = Map.of(
			"1", "Legal Proceedings", "1A", "Risk Factors", "2", "Unregistered Sales and Use of Proceeds",
			"3", "Defaults Upon Senior Securities", "4", "Mine Safety Disclosures", "5", "Other Information",
			"6", "Exhibits");

	private final boolean tenQ;
	private String part;
	private String current = COVER;
	private String currentNote;
	private boolean awaitingNoteTitle;
	private int lastNoteNo;
	private boolean pastLastItem;

	public SectionDetector(String docType) {
		this.tenQ = docType != null && docType.toUpperCase(Locale.ROOT).startsWith("10-Q");
	}

	public String current() {
		return current;
	}

	/** The current "Note N Title" within the section, or null. Reset whenever the section changes. */
	public String currentNote() {
		return currentNote;
	}

	private void setSection(String section) {
		if (!section.equals(current)) {
			currentNote = null;
			lastNoteNo = 0;
			awaitingNoteTitle = false;
		}
		current = section;
	}

	/** Feeds one paragraph; returns true if it was a heading. */
	public boolean accept(String paragraph) {
		String p = paragraph.strip();
		if (awaitingNoteTitle) {
			awaitingNoteTitle = false;
			if (p.length() <= 120 && !p.isEmpty() && Character.isUpperCase(p.charAt(0)) && !p.endsWith(".")
					&& !ITEM.matcher(p).matches() && !NOTE.matcher(p).matches() && !BARE_NOTE.matcher(p).matches()) {
				currentNote = currentNote + " " + titleCase(p);
				return true;
			}
		}
		if (p.length() > 150) {
			return false;
		}
		Matcher bareNote = BARE_NOTE.matcher(p);
		if (bareNote.matches()) {
			currentNote = "Note " + bareNote.group(1);
			lastNoteNo = Integer.parseInt(bareNote.group(1));
			awaitingNoteTitle = true;
			return true;
		}
		Matcher numbered = NUMBERED_NOTE.matcher(p);
		if (numbered.matches() && current.contains("Financial Statements")
				&& Integer.parseInt(numbered.group(1)) == lastNoteNo + 1) {
			lastNoteNo++;
			currentNote = "Note " + lastNoteNo + " " + titleCase(numbered.group(2).strip());
			return true;
		}
		Matcher note = NOTE.matcher(p);
		if (note.matches()) {
			currentNote = "Note " + note.group(1) + " " + titleCase(note.group(2).strip());
			lastNoteNo = Integer.parseInt(note.group(1));
			return true;
		}
		Matcher item = ITEM.matcher(p);
		if (item.matches()) {
			String explicitPart = item.group(1);
			String no = item.group(2).toUpperCase(Locale.ROOT);
			return tenQ ? acceptTenQ(explicitPart, no) : acceptTenK(no);
		}
		Matcher partM = PART.matcher(p);
		if (partM.matches() && (partM.group(2).isEmpty() || Character.isUpperCase(partM.group(2).charAt(0)))) {
			part = partM.group(1);
			return true;
		}
		// Filings with a cross-reference index (e.g. JPM) put MD&A and the financial statements outside the
		// standard item headings: before any item (10-Q) or after Item 15 (10-K). Label them by their own headings.
		if (current.equals(COVER) || current.endsWith(CROSS_REF) || pastLastItem) {
			if (MDA.matcher(p).matches()) {
				setSection((tenQ ? "Part I Item 2 MD&A" : "Item 7 MD&A") + CROSS_REF);
				return true;
			}
			if (FINANCIALS.matcher(p).matches()) {
				setSection((tenQ ? "Part I Item 1 Financial Statements" : "Item 8 Financial Statements") + CROSS_REF);
				return true;
			}
		}
		return false;
	}

	/** "DERIVATIVES" -> "Derivatives"; mixed-case titles are kept as written. */
	static String titleCase(String s) {
		if (s.chars().anyMatch(Character::isLowerCase)) {
			return s;
		}
		StringBuilder sb = new StringBuilder();
		for (String w : s.toLowerCase(Locale.ROOT).split(" ")) {
			if (sb.length() > 0) {
				sb.append(' ');
			}
			sb.append(w.isEmpty() ? w : Character.toUpperCase(w.charAt(0)) + w.substring(1));
		}
		return sb.toString();
	}

	private boolean acceptTenK(String no) {
		String title = TEN_K.get(no);
		if (title == null) {
			return false;
		}
		setSection("Item " + no + " " + title);
		pastLastItem = no.equals("15") || no.equals("16");
		return true;
	}

	private boolean acceptTenQ(String explicitPart, String no) {
		String p = explicitPart != null ? explicitPart : (part != null ? part : "I");
		if (no.equals("1A")) {
			p = "II"; // Risk factors only exist in Part II of a 10-Q
		}
		String title = (p.equals("II") ? TEN_Q_PART_II : TEN_Q_PART_I).get(no);
		if (title == null) {
			return false;
		}
		part = p;
		setSection("Part " + p + " Item " + no + " " + title);
		return true;
	}

}
