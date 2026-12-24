package com.praxis.lab.ingest;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import org.jsoup.nodes.Element;

/**
 * Turns an HTML table into text rows with the column headers repeated on each value, e.g.
 * "Net sales | Three Months Ended October 31, 2026 | $180,000". Tables with no numeric cells, or only one row,
 * are layout tables (headings, cover page): their rows come back as plain text lines.
 */
public final class TableText {

	public static final Pattern UNITS = Pattern.compile(
			"(?i)\\b(?:in|amounts in|dollars in|\\$ in)\\s+(?:millions|billions|thousands)\\b");

	private static final Pattern NUMBER = Pattern.compile("\\d[\\d,]*(?:\\.\\d+)?");
	private static final Pattern YEAR = Pattern.compile("(?:19|20)\\d{2}");
	private static final Pattern CLOSER = Pattern.compile("[)%]+");

	public record Result(boolean dataTable, List<String> rows, List<String> textRows, String units) {
	}

	private record Cell(String text, int col, int span) {
	}

	private TableText() {
	}

	public static Result convert(Element table) {
		List<List<Cell>> rows = new ArrayList<>();
		for (Element tr : table.select("tr")) {
			if (tr.closest("table") != table) {
				continue; // nested table row
			}
			List<Cell> cells = new ArrayList<>();
			int col = 0;
			for (Element td : tr.children()) {
				if (!td.normalName().equals("td") && !td.normalName().equals("th")) {
					continue;
				}
				int span = parseSpan(td.attr("colspan"));
				cells.add(new Cell(TextUtil.normalize(td.text()), col, span));
				col += span;
			}
			if (cells.stream().anyMatch(c -> !c.text().isEmpty())) {
				rows.add(cells);
			}
		}

		String units = findUnits(rows);
		int firstData = -1;
		for (int i = 0; i < rows.size() && firstData < 0; i++) {
			if (rows.get(i).stream().anyMatch(c -> c.col() > 0 && isNumber(c.text()))) {
				firstData = i;
			}
		}
		if (firstData < 0 || rows.size() < 2) {
			List<String> text = rows.stream()
				.map(r -> String.join(" ", r.stream().map(Cell::text).filter(t -> !t.isEmpty()).toList()))
				.toList();
			return new Result(false, List.of(), text, units);
		}

		// Column headers: every non-empty header-row cell applies to each column it spans.
		Map<Integer, List<String>> headers = new LinkedHashMap<>();
		for (int i = 0; i < firstData; i++) {
			for (Cell c : rows.get(i)) {
				if (c.text().isEmpty() || c.col() == 0 || UNITS.matcher(c.text()).find()) {
					continue;
				}
				for (int k = c.col(); k < c.col() + c.span(); k++) {
					List<String> parts = headers.computeIfAbsent(k, x -> new ArrayList<>());
					if (parts.isEmpty() || !parts.get(parts.size() - 1).equals(c.text())) {
						parts.add(c.text());
					}
				}
			}
		}

		List<String> out = new ArrayList<>();
		for (int i = firstData; i < rows.size(); i++) {
			String row = rowText(rows.get(i), headers);
			if (!row.isEmpty()) {
				out.add(row);
			}
		}
		return new Result(true, out, List.of(), units);
	}

	private static String rowText(List<Cell> cells, Map<Integer, List<String>> headers) {
		String label = null;
		List<String> lines = new ArrayList<>();
		List<Cell> values = new ArrayList<>();
		String pending = "";
		for (Cell c : cells) {
			String t = c.text();
			if (t.isEmpty()) {
				continue;
			}
			if (label == null && values.isEmpty() && !isNumber(t) && !t.equals("$")) {
				label = t;
				continue;
			}
			if (t.equals("$")) {
				pending = "$";
				continue;
			}
			if (CLOSER.matcher(t).matches() && !values.isEmpty()) {
				Cell last = values.remove(values.size() - 1);
				values.add(new Cell(last.text() + t, last.col(), last.span()));
				continue;
			}
			values.add(new Cell(pending + t, c.col(), c.span()));
			pending = "";
		}
		if (values.isEmpty()) {
			return label == null ? "" : label;
		}
		for (Cell v : values) {
			List<String> parts = new ArrayList<>();
			if (label != null) {
				parts.add(label);
			}
			String header = headerFor(v, headers);
			if (!header.isEmpty()) {
				parts.add(header);
			}
			parts.add(v.text());
			lines.add(String.join(" | ", parts));
		}
		return String.join("\n", lines);
	}

	private static String headerFor(Cell v, Map<Integer, List<String>> headers) {
		for (int k = v.col(); k < v.col() + v.span(); k++) {
			List<String> parts = headers.get(k);
			if (parts != null && !parts.isEmpty()) {
				return String.join(" ", parts);
			}
		}
		return "";
	}

	private static String findUnits(List<List<Cell>> rows) {
		for (List<Cell> r : rows) {
			for (Cell c : r) {
				if (c.text().length() <= 160 && UNITS.matcher(c.text()).find()) {
					return c.text();
				}
			}
		}
		return null;
	}

	/** Units phrase inside a short preceding paragraph, e.g. "(In millions, except per share amounts)". */
	static String unitsIn(String paragraph) {
		if (paragraph == null || paragraph.length() > 300) {
			return null;
		}
		Matcher m = UNITS.matcher(paragraph);
		return m.find() ? paragraph : null;
	}

	static boolean isNumber(String t) {
		String core = t.replace("$", "").replace("(", "").replace(")", "").replace("%", "").strip();
		if (core.startsWith("-") || core.startsWith("–") || core.startsWith("—")) {
			core = core.substring(1).strip();
		}
		return NUMBER.matcher(core).matches() && !YEAR.matcher(t.strip()).matches();
	}

	private static int parseSpan(String s) {
		try {
			return Math.max(1, Math.min(50, Integer.parseInt(s.strip())));
		}
		catch (NumberFormatException e) {
			return 1;
		}
	}

}
