package com.praxis.lab.ingest;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/** Builds "Company | Form | Period | Section | Note | units" from the registry row and the chunk. */
public final class ContextHeader {

	private static final Pattern SCALE = Pattern.compile("(?i)\\bin\\s+(millions|billions|thousands)\\b");
	private static final Pattern FILED = Pattern.compile("(?i),\\s*filed\\b.*$");

	private ContextHeader() {
	}

	public static String build(String company, String docType, String period, String section, String unitsLine) {
		return build(company, docType, period, section, null, unitsLine);
	}

	public static String build(String company, String docType, String period, String section, String subsection,
			String unitsLine) {
		List<String> parts = new ArrayList<>();
		add(parts, company);
		add(parts, docType);
		add(parts, period == null ? null : FILED.matcher(period).replaceAll(""));
		add(parts, section);
		add(parts, subsection);
		add(parts, units(unitsLine));
		return String.join(" | ", parts);
	}

	/** "(Amounts in millions, except per share)" or "...(dollars in millions):" -> "in millions". */
	static String units(String unitsLine) {
		if (unitsLine == null) {
			return null;
		}
		Matcher m = SCALE.matcher(unitsLine);
		return m.find() ? "in " + m.group(1).toLowerCase(Locale.ROOT) : null;
	}

	private static void add(List<String> parts, String s) {
		if (s != null && !s.isBlank()) {
			parts.add(s.strip());
		}
	}

}
