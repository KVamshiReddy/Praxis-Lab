package com.praxis.lab.tutor;

import java.math.BigDecimal;
import java.util.List;
import java.util.Optional;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Repository;

@Repository
public class JdbcUsageLedger implements UsageLedger {

	/** Seeded by V6__demo_student.sql. */
	static final String DEMO_EMAIL = "demo-student@example.com";

	private final JdbcTemplate jdbc;

	public JdbcUsageLedger(JdbcTemplate jdbc) {
		this.jdbc = jdbc;
	}

	@Override
	public Optional<BigDecimal> capFor(long studentId) {
		List<BigDecimal> caps = jdbc.queryForList("SELECT cost_cap_usd FROM students WHERE id = ?", BigDecimal.class,
				studentId);
		return caps.stream().findFirst();
	}

	@Override
	public BigDecimal spent(long studentId) {
		return jdbc.queryForObject("SELECT coalesce(sum(cost), 0) FROM usage_logs WHERE student_id = ?",
				BigDecimal.class, studentId);
	}

	@Override
	public void log(long studentId, String action, int tokens, BigDecimal cost) {
		jdbc.update("INSERT INTO usage_logs (student_id, action, tokens, cost) VALUES (?, ?, ?, ?)", studentId, action,
				tokens, cost);
	}

	@Override
	public long demoStudentId() {
		return seededStudentId(DEMO_EMAIL).orElseThrow(() -> new IllegalStateException("seeded demo student is missing"));
	}

	@Override
	public Optional<Long> seededStudentId(String email) {
		return jdbc.queryForList("SELECT id FROM students WHERE seeded AND email = ?", Long.class, email).stream()
			.findFirst();
	}

}
