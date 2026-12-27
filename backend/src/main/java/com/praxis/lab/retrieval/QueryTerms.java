package com.praxis.lab.retrieval;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.regex.Pattern;

/**
 * Turns a natural-language question into search terms: drops question words and common stop words, keeps
 * numbers, years, form names ("10-K") and finance terms. If nothing is left, the original text is used.
 */
public record QueryTerms(List<String> terms, String text) {

	/** Question words, auxiliaries and filler that carry no meaning for full-text search. */
	static final Set<String> STOP_WORDS = Set.of(
			// question words
			"what", "which", "who", "whom", "whose", "when", "where", "why", "how", "much", "many",
			// auxiliaries
			"is", "are", "was", "were", "be", "been", "being", "am", "do", "does", "did", "doing", "done",
			"has", "have", "had", "having", "can", "could", "would", "should", "will", "shall", "may", "might", "must",
			// articles, pronouns, prepositions, conjunctions
			"a", "an", "the", "this", "that", "these", "those", "it", "its", "they", "them", "their", "theirs", "we",
			"our", "ours", "you", "your", "i", "me", "my", "he", "she", "his", "her", "of", "in", "on", "at", "by",
			"for", "to", "from", "with", "about", "into", "over", "as", "and", "or", "but", "if", "so", "than", "then",
			"there", "here", "any", "some", "all", "each", "every", "very", "also", "just", "only",
			// conversational filler
			"say", "says", "said", "tell", "please", "explain", "describe", "show", "give", "list", "main", "key",
			"major", "biggest", "largest", "top", "primary", "important", "overall", "general", "kind", "kinds",
			"type", "types", "thing", "things", "lot", "really", "know", "think", "like",
			// period words: filings label periods by date ("2026", "Three Months Ended ..."), rarely with these
			"fiscal", "year", "years", "annual", "quarter", "quarters");

	private static final Pattern EDGE_PUNCT = Pattern.compile("^[^\\p{L}\\p{N}]+|[^\\p{L}\\p{N}%]+$");
	private static final Pattern POSSESSIVE = Pattern.compile("(?i)['’]s$");

	/**
	 * One group per term: the term plus its synonyms. Two adjacent terms that form a synonym key ("net sales")
	 * become one phrase group. If no terms are left, one group holding the original text.
	 */
	public List<List<String>> groups(Synonyms synonyms) {
		if (terms.isEmpty()) {
			return text.isBlank() ? List.of() : List.of(List.of(text));
		}
		List<List<String>> out = new ArrayList<>();
		for (int i = 0; i < terms.size(); i++) {
			String t = terms.get(i);
			if (i + 1 < terms.size() && synonyms.has(t + " " + terms.get(i + 1))) {
				t = t + " " + terms.get(++i);
			}
			List<String> g = new ArrayList<>();
			g.add(t);
			g.addAll(synonyms.of(t));
			out.add(List.copyOf(g));
		}
		return out;
	}

	/** True if no terms were left and the search falls back to the original text. */
	public boolean isFallback() {
		return terms.isEmpty();
	}

	public static QueryTerms of(String question) {
		if (question == null || question.isBlank()) {
			return new QueryTerms(List.of(), "");
		}
		List<String> kept = new ArrayList<>();
		for (String raw : question.strip().split("\\s+")) {
			String w = EDGE_PUNCT.matcher(raw).replaceAll("");
			w = POSSESSIVE.matcher(w).replaceAll("");
			w = EDGE_PUNCT.matcher(w).replaceAll("");
			if (w.isEmpty()) {
				continue;
			}
			boolean hasDigit = w.chars().anyMatch(Character::isDigit);
			if (hasDigit || !STOP_WORDS.contains(w.toLowerCase(Locale.ROOT))) {
				kept.add(w);
			}
		}
		String text = kept.isEmpty() ? question.strip() : String.join(" ", kept);
		return new QueryTerms(List.copyOf(kept), text);
	}

}
