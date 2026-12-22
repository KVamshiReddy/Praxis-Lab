package com.praxis.lab.sources;

import java.time.LocalDate;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.regex.Pattern;

/**
 * Parses the markdown registry table. Columns are found by header name, so their order may change.
 * Pure function of the input text: no Spring, no I/O.
 */
public final class RegistryParser {

	static final String COL_NO = "#";
	static final String COL_COMPANY = "Company or publisher";
	static final String COL_TITLE = "Document";
	static final String COL_TYPE = "Type";
	static final String COL_PERIOD = "Period or date";
	static final String COL_URL = "URL";
	static final String COL_OWNER = "Owner";
	static final String COL_VERSION = "Version";
	static final String COL_DATE_ADDED = "Date added";
	static final String COL_EXPIRY = "Expiry date";
	static final String COL_LICENSE = "License";
	static final String COL_NOTES = "Notes";

	private static final List<String> REQUIRED = List.of(COL_NO, COL_COMPANY, COL_TITLE, COL_TYPE, COL_PERIOD,
			COL_URL, COL_OWNER, COL_VERSION, COL_DATE_ADDED, COL_EXPIRY, COL_LICENSE, COL_NOTES);

	private static final Set<String> FILING_TYPES = Set.of("10-k", "10-q", "10-k/a", "10-q/a", "8-k");
	private static final Set<String> COMPANY_STOP_WORDS = Set.of("inc", "corporation", "corp", "co", "company",
			"ltd", "plc", "llc");
	private static final Pattern PARENTHETICAL = Pattern.compile("\\([^)]*\\)");
	private static final Pattern FORM_HYPHEN = Pattern.compile("(\\d)-([a-z])\\b"); // 10-k -> 10k
	private static final Pattern NON_ALNUM = Pattern.compile("[^a-z0-9]+");

	private RegistryParser() {
	}

	public static List<RegistryEntry> parse(String markdown) {
		List<String> lines = markdown.lines().map(String::strip).toList();
		int headerIdx = -1;
		Map<String, Integer> cols = null;
		for (int i = 0; i < lines.size(); i++) {
			if (lines.get(i).startsWith("|")) {
				Map<String, Integer> candidate = indexHeader(splitRow(lines.get(i)));
				if (candidate.keySet().containsAll(REQUIRED)) {
					headerIdx = i;
					cols = candidate;
					break;
				}
			}
		}
		if (cols == null) {
			throw new IllegalArgumentException("Registry table not found; expected header columns " + REQUIRED);
		}

		List<RegistryEntry> entries = new ArrayList<>();
		Set<Integer> seen = new java.util.HashSet<>();
		for (int i = headerIdx + 1; i < lines.size(); i++) {
			String line = lines.get(i);
			if (!line.startsWith("|")) {
				break; // end of table
			}
			List<String> cells = splitRow(line);
			if (cells.stream().allMatch(c -> c.matches(":?-+:?"))) {
				continue; // separator row
			}
			if (cells.size() < cols.size()) {
				throw new IllegalArgumentException("Line " + (i + 1) + ": expected " + cols.size() + " cells, got "
						+ cells.size());
			}
			RegistryEntry e = toEntry(cells, cols, i + 1);
			if (!seen.add(e.registryNo())) {
				throw new IllegalArgumentException("Line " + (i + 1) + ": duplicate registry number " + e.registryNo());
			}
			entries.add(e);
		}
		return entries;
	}

	private static RegistryEntry toEntry(List<String> cells, Map<String, Integer> cols, int lineNo) {
		try {
			int no = Integer.parseInt(cell(cells, cols, COL_NO));
			String company = cell(cells, cols, COL_COMPANY);
			String title = cell(cells, cols, COL_TITLE);
			String type = cell(cells, cols, COL_TYPE);
			String version = cell(cells, cols, COL_VERSION);
			String url = cell(cells, cols, COL_URL);
			return new RegistryEntry(no, company, title, type, cell(cells, cols, COL_PERIOD), url,
					cell(cells, cols, COL_OWNER), version, date(cell(cells, cols, COL_DATE_ADDED)),
					date(cell(cells, cols, COL_EXPIRY)), cell(cells, cols, COL_LICENSE),
					emptyToNull(cell(cells, cols, COL_NOTES)), localFilename(no, company, title, type, version, url));
		}
		catch (RuntimeException ex) {
			throw new IllegalArgumentException("Line " + lineNo + ": " + ex.getMessage(), ex);
		}
	}

	/**
	 * NN-slug.ext. Filings: company + form + period from Version (01-apple-10k-fy2026.htm).
	 * Guides: title slug, saved as PDF unless the URL is .htm/.html (11-how-to-read-a-10k.pdf).
	 */
	static String localFilename(int no, String company, String title, String docType, String version, String url) {
		String prefix = String.format("%02d-", no);
		String type = docType.toLowerCase(Locale.ROOT);
		if (FILING_TYPES.contains(type)) {
			String periodTag = version.toLowerCase(Locale.ROOT).replace(type, " ");
			return prefix + String.join("-", companySlug(company), slug(docType), slug(periodTag)) + ".htm";
		}
		return prefix + slug(PARENTHETICAL.matcher(title).replaceAll(" ")) + ".pdf";
	}

	static String companySlug(String company) {
		String s = slug(company);
		return String.join("-", java.util.Arrays.stream(s.split("-"))
				.filter(w -> !w.isEmpty() && !COMPANY_STOP_WORDS.contains(w))
				.toList());
	}

	static String slug(String text) {
		String s = text.toLowerCase(Locale.ROOT).replace("'", "").replace("’", "");
		s = FORM_HYPHEN.matcher(s).replaceAll("$1$2");
		s = NON_ALNUM.matcher(s).replaceAll("-");
		return s.replaceAll("^-+|-+$", "");
	}

	private static List<String> splitRow(String line) {
		String inner = line.strip();
		if (inner.startsWith("|")) {
			inner = inner.substring(1);
		}
		if (inner.endsWith("|")) {
			inner = inner.substring(0, inner.length() - 1);
		}
		List<String> cells = new ArrayList<>();
		for (String c : inner.split("\\|", -1)) {
			cells.add(c.strip());
		}
		return cells;
	}

	private static Map<String, Integer> indexHeader(List<String> header) {
		Map<String, Integer> m = new HashMap<>();
		for (int i = 0; i < header.size(); i++) {
			m.putIfAbsent(header.get(i), i);
		}
		return m;
	}

	private static String cell(List<String> cells, Map<String, Integer> cols, String name) {
		return cells.get(cols.get(name));
	}

	private static LocalDate date(String s) {
		return s.isBlank() ? null : LocalDate.parse(s);
	}

	private static String emptyToNull(String s) {
		return s.isBlank() ? null : s;
	}

}
