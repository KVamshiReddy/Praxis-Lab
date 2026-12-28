package com.praxis.lab.agent;

import java.math.BigDecimal;
import java.util.List;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RestController;

import com.praxis.lab.agent.AgentRecords.Run;
import com.praxis.lab.agent.AgentRecords.RunKind;
import com.praxis.lab.jobtask.TaskAttemptService;
import com.praxis.lab.tutor.UsageLedger;

/**
 * Professor View. NOT ACCESS CONTROLLED YET: there are no accounts, so anyone who can reach the API can read these.
 * Login and a professor role are needed before real use. Every response says so in its warnings.
 */
@RestController
public class ProfessorController {

	/** The gold runner is a seeded system student (V7), not a student in the class. */
	static final String GOLD_RUNNER_EMAIL = "gold-runner@example.com";

	public record TaskAttemptLine(long id, String taskId, String status, int flagCount) {
	}

	public record AgentLine(long id, String name, boolean seeded, int versions, BigDecimal ownPassRate,
			BigDecimal heldoutPassRate, boolean contaminated, int flagCount) {
	}

	public record StudentLine(long id, String displayName, boolean seeded, List<TaskAttemptLine> taskAttempts,
			List<AgentLine> agents, BigDecimal totalCostUsd, BigDecimal capUsd, int flagCount) {
	}

	public record Overview(List<StudentLine> students, List<String> warnings) {
	}

	private record StudentRow(long id, String displayName, boolean seeded) {
	}

	private record AttemptRow(long id, String taskId, String status) {
	}

	private final JdbcTemplate jdbc;

	private final TaskAttemptService attempts;

	private final AgentService agents;

	private final AgentReportService reports;

	private final JdbcAgentStore store;

	private final UsageLedger ledger;

	public ProfessorController(JdbcTemplate jdbc, TaskAttemptService attempts, AgentService agents,
			AgentReportService reports, JdbcAgentStore store, UsageLedger ledger) {
		this.jdbc = jdbc;
		this.attempts = attempts;
		this.agents = agents;
		this.reports = reports;
		this.store = store;
		this.ledger = ledger;
	}

	@GetMapping("/api/professor/overview")
	public Overview overview() {
		List<StudentRow> students = jdbc.query(
				"SELECT id, display_name, seeded FROM students WHERE email <> ? ORDER BY id",
				(rs, i) -> new StudentRow(rs.getLong("id"), rs.getString("display_name"), rs.getBoolean("seeded")),
				GOLD_RUNNER_EMAIL);
		List<StudentLine> lines = students.stream().map(this::student).toList();
		return new Overview(lines, List.of(AgentReportService.ACCESS_WARNING, "Flags are hints only. A person decides."));
	}

	private StudentLine student(StudentRow s) {
		List<TaskAttemptLine> tasks = jdbc
			.query("SELECT id, task_id, status FROM task_attempts WHERE student_id = ? ORDER BY id",
					(rs, i) -> new AttemptRow(rs.getLong("id"), rs.getString("task_id"), rs.getString("status")),
					s.id())
			.stream()
			.map(a -> new TaskAttemptLine(a.id(), a.taskId(), a.status(), attempts.report(a.id()).flags().size()))
			.toList();
		List<AgentLine> agentLines = store.agentsOf(s.id()).stream().map(a -> {
			List<Run> runs = store.runsOf(a.id());
			Run held = AgentRunService.latestDone(runs, RunKind.HELDOUT).orElse(null);
			return new AgentLine(a.id(), a.name(), a.seeded(), store.versions(a.id()).size(),
					AgentRunService.latestDone(runs, RunKind.OWN).map(Run::passRate).orElse(null),
					held == null ? null : held.passRate(), held != null && held.contaminated(),
					reports.report(a.id()).flags().size());
		}).toList();
		int flags = tasks.stream().mapToInt(TaskAttemptLine::flagCount).sum()
				+ agentLines.stream().mapToInt(AgentLine::flagCount).sum();
		return new StudentLine(s.id(), s.displayName(), s.seeded(), tasks, agentLines, ledger.spent(s.id()),
				ledger.capFor(s.id()).orElse(null), flags);
	}

	/** The professor's record of one agent. Not access controlled yet (see the class comment). */
	@GetMapping("/api/agents/{id}/report")
	public AgentReport report(@PathVariable long id) {
		agents.agent(id);
		return reports.report(id);
	}

}
