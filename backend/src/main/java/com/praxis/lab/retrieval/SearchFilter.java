package com.praxis.lab.retrieval;

import java.util.List;
import java.util.Locale;

/**
 * Optional restrictions on a search. companies: registry company names (empty = all companies).
 * form: "10-K" or "10-Q" (null = both). Sources that are not company filings (Investor.gov / SEC guides)
 * are never filtered out, so general "how do I read a 10-K" material stays searchable.
 */
public record SearchFilter(List<String> companies, String form) {

	public static final SearchFilter NONE = new SearchFilter(List.of(), null);

	public SearchFilter {
		companies = companies == null ? List.of() : List.copyOf(companies);
		if (form != null && !form.isBlank()) {
			form = form.strip().toUpperCase(Locale.ROOT);
			if (!form.equals("10-K") && !form.equals("10-Q")) {
				throw new IllegalArgumentException("form must be 10-K or 10-Q, got '" + form + "'");
			}
		}
		else {
			form = null;
		}
	}

	public boolean isEmpty() {
		return companies.isEmpty() && form == null;
	}

}
