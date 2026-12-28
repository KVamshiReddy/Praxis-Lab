package com.praxis.lab.jobtask;

import java.util.List;

import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

/**
 * Job tasks and attempts. Students get the brief and check labels only; expected values, source notes and traps are
 * in the professor's report.
 */
@RestController
public class JobTaskController {

	public record TaskCard(String id, String title, List<String> companies, String teaser, int checks) {
	}

	public record CheckLabel(String id, String label) {
	}

	public record TaskDetail(String id, String title, String brief, List<String> companies, List<CheckLabel> checks) {
	}

	public record NewAttempt(Long studentId) {
	}

	public record CitationOpened(Long chunkId) {
	}

	public record Problem(String error) {
	}

	private final JobTaskCatalog catalog;

	private final TaskAttemptService attempts;

	public JobTaskController(JobTaskCatalog catalog, TaskAttemptService attempts) {
		this.catalog = catalog;
		this.attempts = attempts;
	}

	@GetMapping("/api/tasks")
	public List<TaskCard> tasks() {
		return catalog.all().stream()
			.map(t -> new TaskCard(t.id(), t.title(), t.companies(), teaser(t.brief()), t.checks().size()))
			.toList();
	}

	@GetMapping("/api/tasks/{id}")
	public TaskDetail task(@PathVariable String id) {
		JobTask t = attempts.task(id);
		return new TaskDetail(t.id(), t.title(), t.brief(), t.companies(),
				t.checks().stream().map(c -> new CheckLabel(c.id(), c.label())).toList());
	}

	@PostMapping("/api/tasks/{id}/attempts")
	@ResponseStatus(HttpStatus.CREATED)
	public TaskAttemptService.AttemptView start(@PathVariable String id,
			@RequestBody(required = false) NewAttempt body) {
		return attempts.create(id, body == null ? null : body.studentId());
	}

	@GetMapping("/api/task-attempts/{id}")
	public TaskAttemptService.AttemptView attempt(@PathVariable long id) {
		return attempts.view(id);
	}

	@PutMapping("/api/task-attempts/{id}")
	public TaskAttemptService.AttemptView save(@PathVariable long id,
			@RequestBody TaskAttemptService.SaveRequest body) {
		return attempts.save(id, body);
	}

	@PostMapping("/api/task-attempts/{id}/events")
	@ResponseStatus(HttpStatus.NO_CONTENT)
	public void event(@PathVariable long id, @RequestBody CitationOpened body) {
		if (body == null || body.chunkId() == null) {
			throw new IllegalArgumentException("chunkId is required");
		}
		attempts.citationOpened(id, body.chunkId());
	}

	@PostMapping("/api/task-attempts/{id}/submit")
	public TaskAttemptService.Summary submit(@PathVariable long id) {
		return attempts.submit(id);
	}

	/** For the professor. There are no accounts yet, so this is not access-controlled. */
	@GetMapping("/api/task-attempts/{id}/report")
	public TaskReport report(@PathVariable long id) {
		return attempts.report(id);
	}

	@ExceptionHandler(TaskAttemptService.NotFoundException.class)
	ResponseEntity<Problem> notFound(RuntimeException e) {
		return ResponseEntity.status(HttpStatus.NOT_FOUND).body(new Problem(e.getMessage()));
	}

	@ExceptionHandler(TaskAttemptService.SubmittedException.class)
	ResponseEntity<Problem> submitted(RuntimeException e) {
		return ResponseEntity.status(HttpStatus.CONFLICT).body(new Problem(e.getMessage()));
	}

	@ExceptionHandler(IllegalArgumentException.class)
	ResponseEntity<Problem> badRequest(RuntimeException e) {
		return ResponseEntity.status(HttpStatus.BAD_REQUEST).body(new Problem(e.getMessage()));
	}

	/** The brief's first sentence, for the task card. */
	static String teaser(String brief) {
		String flat = brief.replaceAll("\\s+", " ").strip();
		int end = flat.indexOf(". ");
		String first = end > 0 ? flat.substring(0, end + 1) : flat;
		return first.length() <= 200 ? first : first.substring(0, 199).strip() + "…";
	}

}
