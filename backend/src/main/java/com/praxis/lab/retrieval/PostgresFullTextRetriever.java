package com.praxis.lab.retrieval;

import java.util.ArrayList;
import java.util.Collections;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.stream.Collectors;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;

/**
 * Postgres full-text search over chunks, active sources only.
 * <ul>
 * <li>The question is reduced to its meaningful terms ({@link QueryTerms}); each term also matches its
 * synonyms from config/synonyms.yml.</li>
 * <li>First every term must match (AND). If that finds fewer than {@value #MIN_ALL_TERM_RESULTS} chunks, a second
 * search matches any term (OR); its results fill the remaining places after the all-terms results.</li>
 * <li>Ranking: ts_rank_cd (cover density) with length normalization, over tsv_weighted, where section and
 * heading words weigh more than body text.</li>
 * </ul>
 */
@Component
public class PostgresFullTextRetriever implements Retriever {

	static final int MIN_ALL_TERM_RESULTS = 3;
	/** ts_rank_cd normalization 1: divide the rank by 1 + log(document length). */
	static final int LENGTH_NORMALIZATION = 1;

	private static final String TERM = "plainto_tsquery('english', ?)";

	private static final String SELECT = """
			SELECT c.id, c.source_id, s.registry_no, s.company_or_publisher, s.title, c.section, c.context_header,
			       c.page, c.chunk_no, c.text, ts_rank_cd(c.tsv_weighted, qx.q, %d) AS score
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
		List<List<String>> groups = QueryTerms.of(query).groups(synonyms);
		if (groups.isEmpty()) {
			return List.of();
		}

		List<RetrievedChunk> results = new ArrayList<>(run(allTerms(groups), "all", groups, capped, f));
		if (results.size() >= Math.min(MIN_ALL_TERM_RESULTS, capped) || groups.size() < 2) {
			return results;
		}
		Set<Long> seen = new HashSet<>();
		results.forEach(r -> seen.add(r.chunkId()));
		List<List<String>> flat = List.of(groups.stream().flatMap(List::stream).toList());
		for (RetrievedChunk r : run(anyTerm(groups), "any", flat, capped, f)) {
			if (results.size() >= capped) {
				break;
			}
			if (seen.add(r.chunkId())) {
				results.add(r);
			}
		}
		return results;
	}

	/** (t1 | syn1a | syn1b) & (t2) & ... — each word parsed and stemmed by plainto_tsquery. */
	static String allTerms(List<List<String>> groups) {
		return groups.stream().map(g -> "(" + g.stream().map(x -> TERM).collect(Collectors.joining(" || ")) + ")")
			.collect(Collectors.joining(" && "));
	}

	/** t1 | syn1a | ... | t2 | ... */
	static String anyTerm(List<List<String>> groups) {
		return "(" + groups.stream().flatMap(List::stream).map(x -> TERM).collect(Collectors.joining(" || ")) + ")";
	}

	private List<RetrievedChunk> run(String tsquery, String match, List<List<String>> groups, int limit,
			SearchFilter f) {
		StringBuilder sql = new StringBuilder(SELECT.formatted(LENGTH_NORMALIZATION, tsquery));
		List<Object> args = new ArrayList<>(groups.stream().flatMap(List::stream).toList());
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
		sql.append("ORDER BY score DESC, c.id\nLIMIT ?");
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
