package com.praxis.lab.jobtask;

import java.math.BigDecimal;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Timestamp;
import java.time.Instant;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Repository;
import org.springframework.transaction.annotation.Transactional;

import com.praxis.lab.tutor.TutorResponse;

@Repository
public class JdbcTaskAttemptStore implements TaskAttemptStore {

	private final JdbcTemplate jdbc;

	public JdbcTaskAttemptStore(JdbcTemplate jdbc) {
		this.jdbc = jdbc;
	}

	@Override
	public long create(String taskId, long studentId) {
		return jdbc.queryForObject("INSERT INTO task_attempts (task_id, student_id) VALUES (?, ?) RETURNING id",
				Long.class, taskId, studentId);
	}

	@Override
	public Optional<TaskAttempt> find(long id) {
		List<TaskAttempt.CheckRow> checks = jdbc.query(
				"SELECT check_id, label, value, status, note FROM task_attempt_checks WHERE attempt_id = ? ORDER BY position",
				(rs, i) -> new TaskAttempt.CheckRow(rs.getString("check_id"), rs.getString("label"), rs.getString("value"),
						TaskAttempt.CheckStatus.valueOf(rs.getString("status")), rs.getString("note")),
				id);
		return jdbc.query("SELECT * FROM task_attempts WHERE id = ?", (rs, i) -> new TaskAttempt(rs.getLong("id"),
				rs.getString("task_id"), rs.getLong("student_id"), TaskAttempt.Status.valueOf(rs.getString("status")),
				rs.getString("answer"),
				new TaskAttempt.Reflections(rs.getString("reflection_ai_helped"), rs.getString("reflection_checked"),
						rs.getString("reflection_next_time")),
				checks, instant(rs, "created_at"), instant(rs, "updated_at"), instant(rs, "submitted_at")), id)
			.stream()
			.findFirst();
	}

	@Override
	@Transactional
	public void save(long id, String answer, TaskAttempt.Reflections r, List<TaskAttempt.CheckRow> checks) {
		jdbc.update("""
				UPDATE task_attempts SET answer = ?, reflection_ai_helped = ?, reflection_checked = ?,
				  reflection_next_time = ?, updated_at = now() WHERE id = ?""", answer, r.aiHelped(), r.checked(),
				r.nextTime(), id);
		jdbc.update("DELETE FROM task_attempt_checks WHERE attempt_id = ?", id);
		for (int i = 0; i < checks.size(); i++) {
			TaskAttempt.CheckRow c = checks.get(i);
			jdbc.update("""
					INSERT INTO task_attempt_checks (attempt_id, position, check_id, label, value, status, note)
					VALUES (?, ?, ?, ?, ?, ?, ?)""", id, i + 1, c.checkId(), c.label(), c.value(), c.status().name(),
					c.note());
		}
	}

	@Override
	public void submit(long id) {
		jdbc.update("UPDATE task_attempts SET status = 'SUBMITTED', submitted_at = now(), updated_at = now() WHERE id = ?",
				id);
	}

	@Override
	@Transactional
	public long addQuestion(long attemptId, String question, TutorResponse r) {
		long qid = jdbc.queryForObject("""
				INSERT INTO task_attempt_questions
				  (attempt_id, question, status, reason, answer, input_tokens, output_tokens, cost_usd)
				VALUES (?, ?, ?, ?, ?, ?, ?, ?) RETURNING id""", Long.class, attemptId, question, r.status().name(),
				r.reason(), r.answer(), r.usage().inputTokens(), r.usage().outputTokens(), r.usage().costUsd());
		for (TutorResponse.Citation c : r.citations()) {
			jdbc.update("""
					INSERT INTO task_attempt_citations
					  (question_id, n, chunk_id, registry_no, title, section, context_header, snippet, text)
					VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?)""", qid, c.n(), c.chunkId(), c.registryNo(), c.title(),
					c.section(), c.contextHeader(), c.snippet(), c.text());
		}
		return qid;
	}

	@Override
	public List<TaskAttempt.Question> questions(long attemptId) {
		Map<Long, List<TutorResponse.Citation>> cites = new LinkedHashMap<>();
		jdbc.query("""
				SELECT c.* FROM task_attempt_citations c JOIN task_attempt_questions q ON q.id = c.question_id
				WHERE q.attempt_id = ? ORDER BY c.question_id, c.n""", (ResultSet rs) -> {
			cites.computeIfAbsent(rs.getLong("question_id"), k -> new ArrayList<>())
				.add(new TutorResponse.Citation(rs.getInt("n"), rs.getLong("chunk_id"),
						(Integer) rs.getObject("registry_no"), rs.getString("title"), rs.getString("section"),
						rs.getString("context_header"), rs.getString("snippet"), rs.getString("text")));
		}, attemptId);
		return jdbc.query("SELECT * FROM task_attempt_questions WHERE attempt_id = ? ORDER BY id", (rs, i) -> {
			long qid = rs.getLong("id");
			TutorResponse response = new TutorResponse(TutorResponse.Status.valueOf(rs.getString("status")),
					rs.getString("reason"), rs.getString("answer"), cites.getOrDefault(qid, List.of()),
					new TutorResponse.Usage(rs.getInt("input_tokens"), rs.getInt("output_tokens"),
							rs.getObject("cost_usd", BigDecimal.class)));
			return new TaskAttempt.Question(qid, rs.getString("question"), response, instant(rs, "asked_at"));
		}, attemptId);
	}

	@Override
	public void addEvent(long attemptId, String kind, long chunkId) {
		jdbc.update("INSERT INTO task_attempt_events (attempt_id, kind, chunk_id) VALUES (?, ?, ?)", attemptId, kind,
				chunkId);
	}

	@Override
	public List<TaskAttempt.Event> events(long attemptId) {
		return jdbc.query("SELECT kind, chunk_id, occurred_at FROM task_attempt_events WHERE attempt_id = ? ORDER BY id",
				(rs, i) -> new TaskAttempt.Event(rs.getString("kind"), rs.getLong("chunk_id"), instant(rs, "occurred_at")),
				attemptId);
	}

	private static Instant instant(ResultSet rs, String column) throws SQLException {
		Timestamp t = rs.getTimestamp(column);
		return t == null ? null : t.toInstant();
	}

}
