package com.praxis.lab.agent;

import java.math.BigDecimal;
import java.sql.Array;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Timestamp;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collection;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.TreeSet;
import java.util.stream.Collectors;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.core.RowMapper;
import org.springframework.stereotype.Repository;
import org.springframework.transaction.annotation.Transactional;

import com.praxis.lab.agent.AgentRecords.Agent;
import com.praxis.lab.agent.AgentRecords.Expectation;
import com.praxis.lab.agent.AgentRecords.FailureTag;
import com.praxis.lab.agent.AgentRecords.Reflection;
import com.praxis.lab.agent.AgentRecords.Run;
import com.praxis.lab.agent.AgentRecords.RunItem;
import com.praxis.lab.agent.AgentRecords.RunKind;
import com.praxis.lab.agent.AgentRecords.RunStatus;
import com.praxis.lab.agent.AgentRecords.Settings;
import com.praxis.lab.agent.AgentRecords.TestCase;
import com.praxis.lab.agent.AgentRecords.Version;
import com.praxis.lab.tutor.AgentProfile.AnswerStyle;

/** Agent Lab rows in Postgres (V9). Versions are only ever inserted, never updated. */
@Repository
public class JdbcAgentStore {

	/** A run item before it is asked: what to ask and how it will be scored. */
	public record NewItem(String questionRef, String questionType, String questionText, Expectation expectation,
			String expectedText) {
	}

	/** The outcome of asking one item. */
	public record ItemResult(String answerText, String status, String reason, List<Long> citationChunkIds,
			Boolean passed, String scoreNote, BigDecimal costUsd, int inputTokens, int outputTokens, boolean outOfScope) {
	}

	private final JdbcTemplate jdbc;

	public JdbcAgentStore(JdbcTemplate jdbc) {
		this.jdbc = jdbc;
	}

	// --- agents ---

	public long createAgent(long studentId, String name, String purpose, String sourceRationale) {
		long id = jdbc.queryForObject("""
				INSERT INTO agent (student_id, name, purpose, source_rationale) VALUES (?, ?, ?, ?) RETURNING id""",
				Long.class, studentId, name, purpose, sourceRationale);
		jdbc.update("INSERT INTO agent_reflection (agent_id) VALUES (?)", id);
		return id;
	}

	public Optional<Agent> agent(long id) {
		return jdbc.query("SELECT * FROM agent WHERE id = ?", AGENT, id).stream().findFirst();
	}

	public List<Agent> agentsOf(long studentId) {
		return jdbc.query("SELECT * FROM agent WHERE student_id = ? ORDER BY id", AGENT, studentId);
	}

	public void updateAgent(long id, String name, String purpose, String sourceRationale) {
		jdbc.update("UPDATE agent SET name = ?, purpose = ?, source_rationale = ?, updated_at = now() WHERE id = ?", name,
				purpose, sourceRationale, id);
	}

	// --- versions ---

	public Version addVersion(long agentId, Settings s) {
		int next = jdbc.queryForObject("SELECT coalesce(max(version_number), 0) + 1 FROM agent_version WHERE agent_id = ?",
				Integer.class, agentId);
		long id = jdbc.queryForObject("""
				INSERT INTO agent_version (agent_id, version_number, instructions, allowed_companies, allowed_forms,
				  max_passages, answer_style)
				VALUES (?, ?, ?, ?::text[], ?::text[], ?, ?) RETURNING id""", Long.class, agentId, next, s.instructions(),
				textArray(s.allowedCompanies()), textArray(s.allowedForms()), s.maxPassages(), s.answerStyle().name());
		jdbc.update("UPDATE agent SET updated_at = now() WHERE id = ?", agentId);
		return version(id).orElseThrow();
	}

	public Optional<Version> version(long versionId) {
		return jdbc.query("SELECT * FROM agent_version WHERE id = ?", VERSION, versionId).stream().findFirst();
	}

	public Optional<Version> version(long agentId, int number) {
		return jdbc.query("SELECT * FROM agent_version WHERE agent_id = ? AND version_number = ?", VERSION, agentId, number)
			.stream()
			.findFirst();
	}

	public List<Version> versions(long agentId) {
		return jdbc.query("SELECT * FROM agent_version WHERE agent_id = ? ORDER BY version_number", VERSION, agentId);
	}

	public Optional<Version> latestVersion(long agentId) {
		return jdbc.query("SELECT * FROM agent_version WHERE agent_id = ? ORDER BY version_number DESC LIMIT 1", VERSION,
				agentId).stream().findFirst();
	}

	// --- test cases ---

	@Transactional
	public void replaceTestCases(long agentId, List<TestCase> cases) {
		jdbc.update("DELETE FROM agent_test_case WHERE agent_id = ?", agentId);
		for (int i = 0; i < cases.size(); i++) {
			TestCase c = cases.get(i);
			jdbc.update("""
					INSERT INTO agent_test_case (agent_id, position, question, expectation, expected_text)
					VALUES (?, ?, ?, ?, ?)""", agentId, i + 1, c.question(), c.expectation().name(), c.expectedText());
		}
	}

	public List<TestCase> testCases(long agentId) {
		return jdbc.query("SELECT * FROM agent_test_case WHERE agent_id = ? ORDER BY position",
				(rs, i) -> new TestCase(rs.getLong("id"), rs.getString("question"),
						Expectation.valueOf(rs.getString("expectation")), rs.getString("expected_text")),
				agentId);
	}

	// --- reflection ---

	public Reflection reflection(long agentId) {
		return jdbc.query("SELECT * FROM agent_reflection WHERE agent_id = ?",
				(rs, i) -> new Reflection(rs.getString("human_checks"), rs.getString("trust_reflection"),
						instant(rs, "updated_at")),
				agentId).stream().findFirst().orElse(Reflection.EMPTY);
	}

	public void saveReflection(long agentId, String humanChecks, String trustReflection) {
		jdbc.update("""
				INSERT INTO agent_reflection (agent_id, human_checks, trust_reflection) VALUES (?, ?, ?)
				ON CONFLICT (agent_id) DO UPDATE SET human_checks = excluded.human_checks,
				  trust_reflection = excluded.trust_reflection, updated_at = now()""", agentId, humanChecks,
				trustReflection);
	}

	// --- runs ---

	/** The next run number for this agent and kind, counted over all its versions. */
	public int nextRunNumber(long agentId, RunKind kind) {
		return jdbc.queryForObject("""
				SELECT coalesce(max(r.run_number), 0) + 1 FROM agent_run r JOIN agent_version v ON v.id = r.agent_version_id
				WHERE v.agent_id = ? AND r.kind = ?""", Integer.class, agentId, kind.name());
	}

	@Transactional
	public long createRun(long versionId, RunKind kind, int runNumber, RunStatus status, String message,
			BigDecimal estimatedMaxUsd, boolean contaminated, int seenCount, List<NewItem> items) {
		long runId = jdbc.queryForObject("""
				INSERT INTO agent_run (agent_version_id, kind, run_number, status, status_message, question_count,
				  estimated_max_usd, contaminated, seen_count, finished_at)
				VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, CASE WHEN ? THEN now() END) RETURNING id""", Long.class, versionId,
				kind.name(), runNumber, status.name(), message, items.size(), estimatedMaxUsd, contaminated, seenCount,
				status.finished());
		for (int i = 0; i < items.size(); i++) {
			NewItem it = items.get(i);
			jdbc.update("""
					INSERT INTO agent_run_item (run_id, position, question_ref, question_type, question_text, expectation,
					  expected_text) VALUES (?, ?, ?, ?, ?, ?, ?)""", runId, i + 1, it.questionRef(), it.questionType(),
					it.questionText(), it.expectation().name(), it.expectedText());
		}
		return runId;
	}

	public void recordItem(long itemId, ItemResult r) {
		jdbc.update("""
				UPDATE agent_run_item SET answer_text = ?, status = ?, reason = ?, citation_chunk_ids = ?::bigint[],
				  passed = ?, score_note = ?, cost_usd = ?, input_tokens = ?, output_tokens = ?, out_of_scope = ?
				WHERE id = ?""", r.answerText(), r.status(), r.reason(), longArray(r.citationChunkIds()), r.passed(),
				r.scoreNote(), r.costUsd(), r.inputTokens(), r.outputTokens(), r.outOfScope(), itemId);
	}

	/** Totals come from the run's items. */
	public void finishRun(long runId, RunStatus status, String message) {
		jdbc.update("""
				UPDATE agent_run r SET status = ?, status_message = ?, finished_at = now(),
				  passed_count = (SELECT count(*) FROM agent_run_item i WHERE i.run_id = r.id AND i.passed),
				  needs_check_count = (SELECT count(*) FROM agent_run_item i
				    WHERE i.run_id = r.id AND i.passed IS NULL AND NOT i.out_of_scope),
				  out_of_scope_count = (SELECT count(*) FROM agent_run_item i WHERE i.run_id = r.id AND i.out_of_scope),
				  cost_usd = (SELECT coalesce(sum(cost_usd), 0) FROM agent_run_item i WHERE i.run_id = r.id),
				  input_tokens = (SELECT coalesce(sum(input_tokens), 0) FROM agent_run_item i WHERE i.run_id = r.id),
				  output_tokens = (SELECT coalesce(sum(output_tokens), 0) FROM agent_run_item i WHERE i.run_id = r.id)
				WHERE id = ?""", status.name(), message, runId);
	}

	/** Runs left RUNNING by a stopped server can never finish; mark them failed. */
	public int failStaleRuns() {
		return jdbc.update("""
				UPDATE agent_run SET status = 'FAILED', finished_at = now(),
				  status_message = 'The server stopped while this run was in progress.' WHERE status = 'RUNNING'""");
	}

	public Optional<Run> run(long runId) {
		return jdbc.query(RUN_SELECT + " WHERE r.id = ?", RUN, runId).stream().findFirst();
	}

	public List<Run> runsOf(long agentId) {
		return jdbc.query(RUN_SELECT + " WHERE v.agent_id = ? ORDER BY r.id", RUN, agentId);
	}

	public Optional<Long> agentOfRun(long runId) {
		return jdbc.queryForList("""
				SELECT v.agent_id FROM agent_run r JOIN agent_version v ON v.id = r.agent_version_id WHERE r.id = ?""",
				Long.class, runId).stream().findFirst();
	}

	public List<RunItem> items(long runId) {
		return jdbc.query("SELECT * FROM agent_run_item WHERE run_id = ? ORDER BY position", ITEM, runId);
	}

	public Optional<RunItem> item(long itemId) {
		return jdbc.query("SELECT * FROM agent_run_item WHERE id = ?", ITEM, itemId).stream().findFirst();
	}

	public void tagFailure(long itemId, FailureTag tag, String explanation) {
		jdbc.update("UPDATE agent_run_item SET failure_tag = ?, failure_explanation = ? WHERE id = ?",
				tag == null ? null : tag.name(), explanation, itemId);
	}

	// --- held-out questions seen ---

	public Set<Integer> seenQuestions(long agentId) {
		return new TreeSet<>(jdbc.queryForList(
				"SELECT heldout_question_id FROM agent_seen_question WHERE agent_id = ?", Integer.class, agentId));
	}

	public void markSeen(long agentId, long runId, Collection<Integer> questionIds) {
		for (int q : questionIds) {
			jdbc.update("""
					INSERT INTO agent_seen_question (agent_id, heldout_question_id, first_seen_run_id) VALUES (?, ?, ?)
					ON CONFLICT DO NOTHING""", agentId, q, runId);
		}
	}

	public String studentName(long studentId) {
		return jdbc.queryForList("SELECT display_name FROM students WHERE id = ?", String.class, studentId).stream()
			.findFirst()
			.orElse(null);
	}

	// --- cost estimate inputs ---

	/**
	 * Average logged cost per question asked (tutor and agents, all students), retries included: the cost of every
	 * model call divided by the number of questions that reached the model. Null when nothing has been logged.
	 */
	public BigDecimal averageCostPerQuestion() {
		return jdbc.queryForObject("""
				SELECT sum(cost) / nullif(count(*) FILTER (WHERE action NOT LIKE '%\\_retry'), 0) FROM usage_logs
				WHERE (action LIKE 'tutor.ask.%' OR action LIKE 'agent.ask.%') AND tokens > 0""", BigDecimal.class);
	}

	// --- mapping ---

	private static final RowMapper<Agent> AGENT = (rs, i) -> new Agent(rs.getLong("id"), rs.getLong("student_id"),
			rs.getString("name"), rs.getString("purpose"), rs.getString("source_rationale"), rs.getBoolean("seeded"),
			instant(rs, "created_at"), instant(rs, "updated_at"));

	private static final RowMapper<Version> VERSION = (rs, i) -> new Version(rs.getLong("id"), rs.getLong("agent_id"),
			rs.getInt("version_number"),
			new Settings(rs.getString("instructions"), strings(rs.getArray("allowed_companies")),
					strings(rs.getArray("allowed_forms")), rs.getInt("max_passages"),
					AnswerStyle.valueOf(rs.getString("answer_style"))),
			instant(rs, "created_at"));

	private static final String RUN_SELECT = """
			SELECT r.*, v.version_number FROM agent_run r JOIN agent_version v ON v.id = r.agent_version_id""";

	private static final RowMapper<Run> RUN = (rs, i) -> new Run(rs.getLong("id"), rs.getLong("agent_version_id"),
			rs.getInt("version_number"), RunKind.valueOf(rs.getString("kind")), rs.getInt("run_number"),
			instant(rs, "started_at"), instant(rs, "finished_at"), RunStatus.valueOf(rs.getString("status")),
			rs.getString("status_message"), rs.getInt("question_count"), rs.getInt("passed_count"),
			rs.getInt("needs_check_count"), rs.getBigDecimal("cost_usd"), rs.getInt("input_tokens"),
			rs.getInt("output_tokens"), rs.getBigDecimal("estimated_max_usd"), rs.getBoolean("contaminated"),
			rs.getInt("seen_count"), rs.getInt("out_of_scope_count"));

	private static final RowMapper<RunItem> ITEM = (rs, i) -> new RunItem(rs.getLong("id"), rs.getLong("run_id"),
			rs.getInt("position"), rs.getString("question_ref"), rs.getString("question_type"),
			rs.getString("question_text"), Expectation.valueOf(rs.getString("expectation")),
			rs.getString("expected_text"), rs.getString("answer_text"), rs.getString("status"), rs.getString("reason"),
			longs(rs.getArray("citation_chunk_ids")), (Boolean) rs.getObject("passed"), rs.getString("score_note"),
			rs.getString("failure_tag") == null ? null : FailureTag.valueOf(rs.getString("failure_tag")),
			rs.getString("failure_explanation"), rs.getBigDecimal("cost_usd"), rs.getInt("input_tokens"),
			rs.getInt("output_tokens"), rs.getBoolean("out_of_scope"));

	/** A Postgres array literal. Values are validated names (companies, forms), quoted and escaped anyway. */
	static String textArray(List<String> values) {
		return values.stream()
			.map(v -> "\"" + v.replace("\\", "\\\\").replace("\"", "\\\"") + "\"")
			.collect(Collectors.joining(",", "{", "}"));
	}

	static String longArray(List<Long> values) {
		return values == null ? "{}" : values.stream().map(String::valueOf).collect(Collectors.joining(",", "{", "}"));
	}

	private static List<String> strings(Array a) throws SQLException {
		return a == null ? List.of() : List.of((String[]) a.getArray());
	}

	private static List<Long> longs(Array a) throws SQLException {
		if (a == null) {
			return List.of();
		}
		Object raw = a.getArray();
		return raw instanceof Long[] l ? List.of(l)
				: new ArrayList<>(Arrays.stream((Object[]) raw).map(o -> ((Number) o).longValue()).toList());
	}

	private static Instant instant(ResultSet rs, String column) throws SQLException {
		Timestamp t = rs.getTimestamp(column);
		return t == null ? null : t.toInstant();
	}

}
