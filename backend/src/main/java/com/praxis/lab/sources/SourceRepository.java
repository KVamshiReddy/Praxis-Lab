package com.praxis.lab.sources;

import java.util.List;

import org.springframework.jdbc.core.RowMapper;
import org.springframework.jdbc.core.namedparam.MapSqlParameterSource;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.stereotype.Repository;

@Repository
public class SourceRepository {

	private static final String SELECT = """
			SELECT id, registry_no, company_or_publisher, title, doc_type, period, url, owner, version,
			       date_added, expiry_date, license, status, local_filename, notes, seeded
			FROM sources
			""";

	private static final String UPSERT = """
			INSERT INTO sources (registry_no, company_or_publisher, title, doc_type, period, url, owner, version,
			                     date_added, expiry_date, license, status, local_filename, notes)
			VALUES (:registryNo, :company, :title, :docType, :period, :url, :owner, :version,
			        :dateAdded, :expiryDate, :license, :status, :localFilename, :notes)
			ON CONFLICT (registry_no) DO UPDATE SET
			    company_or_publisher = EXCLUDED.company_or_publisher,
			    title                = EXCLUDED.title,
			    doc_type             = EXCLUDED.doc_type,
			    period               = EXCLUDED.period,
			    url                  = EXCLUDED.url,
			    owner                = EXCLUDED.owner,
			    version              = EXCLUDED.version,
			    date_added           = EXCLUDED.date_added,
			    expiry_date          = EXCLUDED.expiry_date,
			    license              = EXCLUDED.license,
			    status               = EXCLUDED.status,
			    local_filename       = EXCLUDED.local_filename,
			    notes                = EXCLUDED.notes
			""";

	private static final RowMapper<Source> MAPPER = (rs, i) -> new Source(
			rs.getLong("id"),
			(Integer) rs.getObject("registry_no"),
			rs.getString("company_or_publisher"),
			rs.getString("title"),
			rs.getString("doc_type"),
			rs.getString("period"),
			rs.getString("url"),
			rs.getString("owner"),
			rs.getString("version"),
			rs.getObject("date_added", java.time.LocalDate.class),
			rs.getObject("expiry_date", java.time.LocalDate.class),
			rs.getString("license"),
			rs.getString("status"),
			rs.getString("local_filename"),
			rs.getString("notes"),
			rs.getBoolean("seeded"));

	private final NamedParameterJdbcTemplate jdbc;

	public SourceRepository(NamedParameterJdbcTemplate jdbc) {
		this.jdbc = jdbc;
	}

	public void upsert(RegistryEntry e, String status) {
		jdbc.update(UPSERT, new MapSqlParameterSource()
				.addValue("registryNo", e.registryNo())
				.addValue("company", e.companyOrPublisher())
				.addValue("title", e.title())
				.addValue("docType", e.docType())
				.addValue("period", e.period())
				.addValue("url", e.url())
				.addValue("owner", e.owner())
				.addValue("version", e.version())
				.addValue("dateAdded", e.dateAdded())
				.addValue("expiryDate", e.expiryDate())
				.addValue("license", e.license())
				.addValue("status", status)
				.addValue("localFilename", e.localFilename())
				.addValue("notes", e.notes()));
	}

	public List<Source> findAll() {
		return jdbc.query(SELECT + " ORDER BY registry_no NULLS LAST, id", MAPPER);
	}

	public List<Source> findExpired() {
		return jdbc.query(SELECT + " WHERE expiry_date < CURRENT_DATE ORDER BY expiry_date, registry_no", MAPPER);
	}

	public int count() {
		Integer n = jdbc.getJdbcTemplate().queryForObject("SELECT count(*) FROM sources", Integer.class);
		return n == null ? 0 : n;
	}

}
