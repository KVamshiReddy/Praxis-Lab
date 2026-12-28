package com.praxis.lab.agent;

import java.util.List;

import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

import com.praxis.lab.agent.AgentRecords.Reflection;
import com.praxis.lab.agent.AgentRecords.RunKind;
import com.praxis.lab.agent.AgentRecords.TestCase;
import com.praxis.lab.agent.AgentRunService.RunLine;
import com.praxis.lab.tutor.TutorResponse;

/**
 * Agent Lab for students. Student scoped like the task endpoints: studentId may be omitted and the seeded demo
 * student is used until there are accounts.
 */
@RestController
public class AgentController {

	/** A version with its latest finished run of each kind. */
	public record VersionScores(AgentRecords.Version version, RunLine latestOwnRun, RunLine latestHeldoutRun) {
	}

	private final AgentService agents;

	private final AgentRunService runs;

	public AgentController(AgentService agents, AgentRunService runs) {
		this.agents = agents;
		this.runs = runs;
	}

	@PostMapping("/api/agents")
	@ResponseStatus(HttpStatus.CREATED)
	public AgentService.AgentDetail create(@RequestBody(required = false) AgentService.CreateRequest body) {
		return agents.create(body);
	}

	@GetMapping("/api/agents")
	public List<AgentService.AgentCard> list(@RequestParam(required = false) Long studentId) {
		return agents.list(studentId);
	}

	@GetMapping("/api/agents/{id}")
	public AgentService.AgentDetail agent(@PathVariable long id) {
		return agents.detail(id);
	}

	@PutMapping("/api/agents/{id}")
	public AgentService.UpdateResult update(@PathVariable long id,
			@RequestBody(required = false) AgentService.UpdateRequest body) {
		return agents.update(id, body);
	}

	@GetMapping("/api/agents/{id}/versions")
	public List<VersionScores> versions(@PathVariable long id) {
		List<RunLine> all = runs.runs(id);
		return agents.versions(id).stream()
			.map(v -> new VersionScores(v, latest(all, v.versionNumber(), RunKind.OWN),
					latest(all, v.versionNumber(), RunKind.HELDOUT)))
			.toList();
	}

	private static RunLine latest(List<RunLine> all, int version, RunKind kind) {
		return all.stream()
			.filter(r -> r.versionNumber() == version && r.kind() == kind
					&& r.status() == AgentRecords.RunStatus.DONE)
			.reduce((x, y) -> y)
			.orElse(null);
	}

	@PostMapping("/api/agents/{id}/ask")
	public TutorResponse ask(@PathVariable long id, @RequestBody(required = false) AgentService.AskRequest body) {
		return agents.ask(id, body);
	}

	@PutMapping("/api/agents/{id}/test-cases")
	public List<TestCase> testCases(@PathVariable long id, @RequestBody(required = false) List<TestCase> body) {
		return agents.replaceTestCases(id, body);
	}

	/** What a run would cost, to show before the student confirms it. */
	@GetMapping("/api/agents/{id}/versions/{n}/runs/estimate")
	public AgentRunService.Estimate estimate(@PathVariable long id, @PathVariable int n, @RequestParam RunKind kind) {
		return runs.estimate(id, n, kind);
	}

	/** Starts the run in the background (202). Poll GET /api/runs/{runId} for progress. */
	@PostMapping("/api/agents/{id}/versions/{n}/runs")
	@ResponseStatus(HttpStatus.ACCEPTED)
	public AgentRunService.RunView start(@PathVariable long id, @PathVariable int n,
			@RequestBody(required = false) AgentRunService.StartRequest body) {
		return runs.start(id, n, body);
	}

	@GetMapping("/api/agents/{id}/runs")
	public List<RunLine> runs(@PathVariable long id) {
		return runs.runs(id);
	}

	@GetMapping("/api/runs/{runId}")
	public AgentRunService.RunView run(@PathVariable long runId) {
		return runs.view(runId);
	}

	@PutMapping("/api/run-items/{itemId}/failure")
	public AgentRunService.ItemView failure(@PathVariable long itemId,
			@RequestBody(required = false) AgentRunService.FailureRequest body) {
		return runs.tagFailure(itemId, body);
	}

	@GetMapping("/api/agents/{id}/compare")
	public AgentRunService.Comparison compare(@PathVariable long id, @RequestParam long runA, @RequestParam long runB) {
		return runs.compare(id, runA, runB);
	}

	@PutMapping("/api/agents/{id}/reflection")
	public Reflection reflection(@PathVariable long id,
			@RequestBody(required = false) AgentService.ReflectionRequest body) {
		return agents.saveReflection(id, body);
	}

	@GetMapping("/api/agents/{id}/summary")
	public AgentRunService.Summary summary(@PathVariable long id) {
		return runs.summary(id);
	}

}
