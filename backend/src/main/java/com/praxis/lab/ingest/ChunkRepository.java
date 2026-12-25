package com.praxis.lab.ingest;

import java.util.List;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Repository;

@Repository
public class ChunkRepository {

	public record SourceForIngest(long id, int registryNo, String companyOrPublisher, String docType, String period,
			String title, String localFilename, String contentHash, int chunkCount) {
	}

	/** A chunk plus the provenance line and heading words stored beside it. */
	public record StoredChunk(Chunker.Chunk chunk, String contextHeader, String heading) {
	}

	public record SectionStat(String section, int chunks, int tokens) {
	}

	private final JdbcTemplate jdbc;

	public ChunkRepository(JdbcTemplate jdbc) {
		this.jdbc = jdbc;
	}

	public List<SourceForIngest> sources() {
		return jdbc.query("""
				SELECT s.id, s.registry_no, s.company_or_publisher, s.doc_type, s.period, s.title, s.local_filename,
				       s.content_hash,
				       (SELECT count(*) FROM chunks c WHERE c.source_id = s.id) AS chunk_count
				FROM sources s
				WHERE s.registry_no IS NOT NULL AND s.local_filename IS NOT NULL
				ORDER BY s.registry_no
				""", (rs, i) -> new SourceForIngest(rs.getLong("id"), rs.getInt("registry_no"),
				rs.getString("company_or_publisher"), rs.getString("doc_type"), rs.getString("period"),
				rs.getString("title"), rs.getString("local_filename"),
				rs.getString("content_hash"), rs.getInt("chunk_count")));
	}

	/** Replaces all chunks of a source and records the new content hash. Call inside a transaction. */
	public void replaceChunks(long sourceId, List<StoredChunk> chunks, String contentHash) {
		jdbc.update("DELETE FROM chunks WHERE source_id = ?", sourceId);
		jdbc.batchUpdate("""
				INSERT INTO chunks (source_id, chunk_no, section, page, text, token_estimate, context_header, heading)
				VALUES (?, ?, ?, ?, ?, ?, ?, ?)
				""", chunks, 500, (ps, sc) -> {
					Chunker.Chunk c = sc.chunk();
					ps.setLong(1, sourceId);
					ps.setInt(2, c.chunkNo());
					ps.setString(3, c.section());
					ps.setObject(4, c.page());
					ps.setString(5, c.text());
					ps.setInt(6, c.tokenEstimate());
					ps.setString(7, sc.contextHeader());
					ps.setString(8, sc.heading());
				});
		jdbc.update("UPDATE sources SET content_hash = ?, ingested_at = now() WHERE id = ?", contentHash, sourceId);
	}

	public List<SectionStat> sectionStats(long sourceId) {
		return jdbc.query("""
				SELECT coalesce(section, '(none)') AS section, count(*) AS chunks, sum(token_estimate) AS tokens
				FROM chunks WHERE source_id = ?
				GROUP BY section ORDER BY min(chunk_no)
				""", (rs, i) -> new SectionStat(rs.getString("section"), rs.getInt("chunks"), rs.getInt("tokens")),
				sourceId);
	}

	public int oversizedChunks(long sourceId) {
		Integer n = jdbc.queryForObject("SELECT count(*) FROM chunks WHERE source_id = ? AND token_estimate > ?",
				Integer.class, sourceId, Chunker.MAX_TOKENS);
		return n == null ? 0 : n;
	}

}
