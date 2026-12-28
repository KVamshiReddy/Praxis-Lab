package com.praxis.lab.retrieval;

import java.util.ArrayList;
import java.util.Collections;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.regex.Pattern;
import java.util.stream.Collectors;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;

/**
 * Postgres full-text search over chunks, active sources only.
 * <ul>
 * <li>The question is reduced to its meaningful terms ({@link QueryTerms}); each term also matches its
 * synonyms from config/synonyms.yml.</li>
 * <li>Both searches always run: every term must match (AND), and any term may match (OR). The results are merged,
 * AND results first, then OR results not already included, up to the limit.</li>
 * <li>Ranking: ts_rank_cd (cover density) with length normalization, over tsv_weighted, where section and
 * heading words weigh more than body text.</li>
 * <li>Number questions ("how much", "total", "was", a dollar word or a year) boost income statements, segment and
 * sales tables, and MD&amp;A. In addition, up to {@value #FIGURE_RESULTS} all-terms chunks holding a figure row for the
 * asked measure and year ("Total net sales | Years Ended September 26, 2026 | 478,834") go first: 10-K before 10-Q
 * (10-Q first if the question says quarter), then income statement, figure table, MD&amp;A, then rank. Plain
 * relevance ranking cannot do this: a long statement table scores 15-40 times lower than narrative text.</li>
 * </ul>
 */
@Component
public class PostgresFullTextRetriever implements Retriever {

	/** ts_rank_cd normalization 1: divide the rank by 1 + log(document length). */
	static final int LENGTH_NORMALIZATION = 1;

	private static final String TERM = "plainto_tsquery('english', ?)";
	private static final String PHRASE = "phraseto_tsquery('english', ?)";

	/** "how much", "total", "was", a dollar word, or a year. */
	static final Pattern NUMBER_QUESTION = Pattern.compile(
			"(?i)\\b(how\\s+much|how\\s+many|total|was|were|dollars?|usd|millions?|billions?)\\b|\\$|\\b(19|20)\\d{2}\\b");

	/** Score multiplier for number questions: income statements, then figure tables, then MD&amp;A. */
	static final String NUMBER_BOOST = """
			CASE
			  WHEN c.heading ~* '(statements? of (operations|income|earnings)|\\mincome statements?\\M|\\mbalance sheets?\\M|statements? of financial (position|condition))'
			       AND c.heading !~* '(comprehensive|average)' THEN 3.0
			  WHEN c.text LIKE 'Table:%' AND coalesce(c.heading, '') ~*
			       '(segment|net sales|revenue|results of operations|financial highlights|products and services)' THEN 2.0
			  WHEN c.section ~* 'MD&A' THEN 1.5
			  ELSE 1.0
			END""";

	/** Sort key putting 10-Q chunks after 10-K and non-filing chunks. */
	static final String ANNUAL_FIRST = "(upper(s.doc_type) LIKE '10-Q%') ASC";

	/** How many figure-row chunks are put first for a number question. */
	static final int FIGURE_RESULTS = 2;
	static final Pattern QUARTER_QUESTION = Pattern.compile(
			"(?i)\\b(quarter|quarters|quarterly|10-q|three\\s+months|six\\s+months|nine\\s+months|q[1-4])\\b");
	private static final Pattern YEAR = Pattern.compile("(19|20)\\d{2}");
	/**
	 * Change and comparison words describe movement or the answer, not the measure: "net sales grow" asks about the net sales row. They are left
	 * out of the figure-row pattern and of the figure query's term match (a statement never says "grow").
	 */
	static final Set<String> CHANGE_WORDS = Set.of("grow", "grew", "grows", "growing", "growth", "increase", "increased",
			"increases", "decrease", "decreased", "decreases", "fall", "fell", "falls", "rise", "rose", "rises", "change",
			"changed", "changes", "drop", "dropped", "drops", "decline", "declined", "declines",
			// comparison words ("which was higher") describe the answer, not the measure
			"higher", "highest", "lower", "lowest", "larger", "largest", "smaller", "smallest", "bigger", "greater",
			"more", "less", "difference");
	private static final Set<String> NOT_A_MEASURE = Set.of("how", "much", "many", "was", "were", "dollars", "dollar",
			"usd", "million", "millions", "billion", "billions",
			// dates ("at December 31, 2025") name the column, not the row
			"january", "february", "march", "april", "may", "june", "july", "august", "september", "october",
			"november", "december");

	private static final String SELECT = """
			SELECT c.id, c.source_id, s.registry_no, s.company_or_publisher, s.title, c.section, c.context_header,
			       c.page, c.chunk_no, c.text, ts_rank_cd(c.tsv_weighted, qx.q, %d) * %s AS score
			FROM chunks c
			JOIN sources s ON s.id = c.source_id
			CROSS JOIN (SELECT %s AS q) qx
			WHERE c.tsv_weighted @@ qx.q AND s.status = 'active'
			""";

	/** Guides and other non-filing sources are never filtered out. */
	private static final String NOT_A_FILING = "s.doc_type !~* '^10-[KQ]'";

	private final JdbcTemplate jdbc;
	private final Synonyms synonyms;

	public PostgresFullTextRetriever(JdbcTemplate jdbc, Synonyms synonyms) {
		this.jdbc = jdbc;
		this.synonyms = synonyms;
	}

	@Override
	public List<RetrievedChunk> search(String query, int limit, SearchFilter filter) {
		if (query == null || query.isBlank()) {
			return List.of();
		}
		SearchFilter f = filter == null ? SearchFilter.NONE : filter;
		int capped = Math.max(1, Math.min(limit, MAX_LIMIT));
		QueryTerms terms = QueryTerms.of(query);
		List<List<String>> groups = terms.groups(synonyms);
		if (groups.isEmpty()) {
			return List.of();
		}
		boolean phrases = !terms.isFallback();
		Boost boost = boost(query, groups);
		boolean annualFirst = !isQuarterQuestion(query);
		String all = allTerms(groups, phrases);

		List<RetrievedChunk> results = new ArrayList<>();
		Set<Long> seen = new HashSet<>();
		if (boost.figureRowRegex() != null) {
			List<List<String>> figureGroups = withoutChangeWords(groups);
			for (RetrievedChunk r : run(allTerms(figureGroups, phrases), "figure", figureGroups, boost,
					Math.min(FIGURE_RESULTS, capped), f, true, annualFirst)) {
				if (seen.add(r.chunkId())) {
					results.add(r);
				}
			}
		}
		for (RetrievedChunk r : run(all, "all", groups, boost, capped, f, false, annualFirst)) {
			if (results.size() >= capped) {
				break;
			}
			if (seen.add(r.chunkId())) {
				results.add(r);
			}
		}
		if (groups.size() < 2) {
			return results;
		}
		for (RetrievedChunk r : run(anyTerm(groups, phrases), "any", groups, boost, capped, f, false, annualFirst)) {
			if (results.size() >= capped) {
				break;
			}
			if (seen.add(r.chunkId())) {
				results.add(r);
			}
		}
		return results;
	}

	static boolean isNumberQuestion(String query) {
		return NUMBER_QUESTION.matcher(query).find();
	}

	/** Score multiplier SQL; for number questions also the figure-row regex (or null) and the preferred form. */
	record Boost(String sql, String figureRowRegex, String preferredForm) {

		static final Boost NONE = new Boost("1.0", null, null);

	}

	static Boost boost(String query, List<List<String>> groups) {
		if (!isNumberQuestion(query)) {
			return Boost.NONE;
		}
		return new Boost(NUMBER_BOOST, figureRowRegex(groups), isQuarterQuestion(query) ? "10-Q" : "10-K");
	}

	/** Mentions a quarter, three/six/nine months, Q1-Q4 or the (latest) quarterly report. */
	static boolean isQuarterQuestion(String query) {
		return QUARTER_QUESTION.matcher(query).find();
	}

	/**
	 * Postgres regex for a table row "[total] measure | ...year... | amount", built from the non-year term groups
	 * (each with its synonyms) and the first year asked; null if no measure words are left.
	 */
	static String figureRowRegex(List<List<String>> groups) {
		List<String> measure = new ArrayList<>();
		String year = null;
		for (List<String> g : groups) {
			String head = g.get(0);
			if (YEAR.matcher(head).matches()) {
				year = year == null ? head : year;
			}
			else if (!NOT_A_MEASURE.contains(head.toLowerCase(java.util.Locale.ROOT)) && !isChangeWord(head)
					&& head.chars().noneMatch(Character::isDigit)) {
				measure.add("(" + g.stream().map(PostgresFullTextRetriever::wordsRegex).collect(Collectors.joining("|"))
						+ ")");
			}
		}
		if (measure.isEmpty()) {
			return null;
		}
		String column = year == null ? "[^\\n|]*" : "[^\\n|]*\\m" + year + "\\M[^\\n|]*";
		// "(a)" or "(1)" after a row label is a footnote mark: "Total assets(a) | 2025 | $4,424,900"
		return "(^|\\n)\\s*(total\\s+)?" + String.join("\\s+", measure) + "(\\s*\\([a-z0-9]\\))*\\s*\\|" + column
				+ "\\|\\s*\\$?\\s*\\(?[0-9]";
	}

	static List<List<String>> withoutChangeWords(List<List<String>> groups) {
		List<List<String>> kept = groups.stream().filter(g -> !isChangeWord(g.get(0))).toList();
		return kept.isEmpty() ? groups : kept;
	}

	private static boolean isChangeWord(String word) {
		return CHANGE_WORDS.contains(word.toLowerCase(java.util.Locale.ROOT));
	}

	/** "net sales" -> "net\\s+sales?": letters only, words joined by whitespace, a trailing s optional. */
	private static String wordsRegex(String phrase) {
		return java.util.Arrays.stream(phrase.toLowerCase(java.util.Locale.ROOT).split("\\s+"))
			.map(w -> w.replaceAll("[^\\p{L}\\p{N}&-]", ""))
			.filter(w -> !w.isEmpty())
			.map(w -> (w.endsWith("s") && w.length() > 3 ? w.substring(0, w.length() - 1) : w) + "s?")
			.collect(Collectors.joining("\\s+"));
	}

	/**
	 * (t1 | syn1a | syn1b) &amp; (t2) &amp; ... — words parsed and stemmed by plainto_tsquery; multi-word terms
	 * ("net sales") by phraseto_tsquery when phrases is true.
	 */
	static String allTerms(List<List<String>> groups, boolean phrases) {
		return groups.stream()
			.map(g -> "(" + g.stream().map(x -> term(x, phrases)).collect(Collectors.joining(" || ")) + ")")
			.collect(Collectors.joining(" && "));
	}

	/** t1 | syn1a | ... | t2 | ... */
	static String anyTerm(List<List<String>> groups, boolean phrases) {
		return "(" + groups.stream().flatMap(List::stream).map(x -> term(x, phrases)).collect(Collectors.joining(" || "))
				+ ")";
	}

	private static String term(String word, boolean phrases) {
		return phrases && word.contains(" ") ? PHRASE : TERM;
	}

	/**
	 * figureRows: only chunks with a figure row, ordered by preferred form, then chunk kind, then score. annualFirst:
	 * 10-K (and non-filing) chunks rank above 10-Q chunks, for questions that do not ask about a quarter.
	 */
	private List<RetrievedChunk> run(String tsquery, String match, List<List<String>> groups, Boost boost, int limit,
			SearchFilter f, boolean figureRows, boolean annualFirst) {
		StringBuilder sql = new StringBuilder(SELECT.formatted(LENGTH_NORMALIZATION, boost.sql(), tsquery));
		List<Object> args = new ArrayList<>(groups.stream().flatMap(List::stream).toList());
		if (figureRows) {
			sql.append("  AND c.text ~* ?\n");
			args.add(boost.figureRowRegex());
		}
		if (!f.isEmpty()) {
			List<String> conditions = new ArrayList<>();
			if (!f.companies().isEmpty()) {
				conditions.add("s.company_or_publisher IN ("
						+ String.join(", ", Collections.nCopies(f.companies().size(), "?")) + ")");
				args.addAll(f.companies());
			}
			if (f.form() != null) {
				conditions.add("upper(s.doc_type) = ?");
				args.add(f.form());
			}
			sql.append("  AND (").append(NOT_A_FILING).append(" OR (").append(String.join(" AND ", conditions))
				.append("))\n");
		}
		if (figureRows) {
			sql.append("ORDER BY (upper(s.doc_type) = ?) DESC, ").append(NUMBER_BOOST).append(" DESC, score DESC, c.id\nLIMIT ?");
			args.add(boost.preferredForm());
		}
		else {
			sql.append("ORDER BY ").append(annualFirst ? ANNUAL_FIRST + ", " : "").append("score DESC, c.id\nLIMIT ?");
		}
		args.add(limit);
		return jdbc.query(sql.toString(), (rs, i) -> new RetrievedChunk(
				rs.getLong("id"),
				rs.getLong("source_id"),
				(Integer) rs.getObject("registry_no"),
				rs.getString("company_or_publisher"),
				rs.getString("title"),
				rs.getString("section"),
				rs.getString("context_header"),
				(Integer) rs.getObject("page"),
				rs.getInt("chunk_no"),
				rs.getDouble("score"),
				rs.getString("text"),
				match), args.toArray());
	}

}
