package com.praxis.lab.retrieval;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;

/** Postgres full-text search over chunks (websearch_to_tsquery + ts_rank), active sources only. */
@Component
public class PostgresFullTextRetriever implements Retriever {

	private static final String SELECT = """
			SELECT c.id, c.source_id, s.registry_no, s.company_or_publisher, s.title, c.section, c.context_header,
			       c.page, c.chunk_no, c.text, ts_rank(c.tsv, q) AS score
			FROM chunks c
			JOIN sources s ON s.id = c.source_id,
			     websearch_to_tsquery('english', ?) AS q
			WHERE c.tsv @@ q AND s.status = 'active'
			""";

	/** Guides and other non-filing sources are never filtered out. */
	private static final String NOT_A_FILING = "s.doc_type !~* '^10-[KQ]'";

	private final JdbcTemplate jdbc;

	public PostgresFullTextRetriever(JdbcTemplate jdbc) {
		this.jdbc = jdbc;
	}

	@Override
	public List<RetrievedChunk> search(String query, int limit, SearchFilter filter) {
		if (query == null || query.isBlank()) {
			return List.of();
		}
		SearchFilter f = filter == null ? SearchFilter.NONE : filter;
		StringBuilder sql = new StringBuilder(SELECT);
		List<Object> args = new ArrayList<>();
		args.add(query);
		if (!f.isEmpty()) {
			List<String> conditions = new ArrayList<>();
			if (!f.companies().isEmpty()) {
				conditions.add("s.company_or_publisher IN (" + String.join(", ", Collections.nCopies(f.companies().size(), "?")) + ")");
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
		args.add(Math.max(1, Math.min(limit, MAX_LIMIT)));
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
				rs.getString("text")), args.toArray());
	}

}
