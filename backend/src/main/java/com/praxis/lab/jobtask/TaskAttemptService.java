package com.praxis.lab.jobtask;

import java.time.Instant;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

import org.springframework.stereotype.Service;

import com.praxis.lab.jobtask.TaskAttempt.CheckRow;
import com.praxis.lab.jobtask.TaskAttempt.CheckStatus;
import com.praxis.lab.jobtask.TaskAttempt.Reflections;
import com.praxis.lab.tutor.TutorResponse;
import com.praxis.lab.tutor.UsageLedger;

/** Task attempts: the worksheet, the tutor questions linked to it, opened citations, and the professor's report. */
@Service
public class TaskAttemptService {

	static final int MAX_ANSWER_CHARS = 10_000;
	static final int MAX_REFLECTION_CHARS = 1_500;
	static final int MAX_CHECK_ROWS = 40;
	static final int MAX_LABEL_CHARS = 200;
	static final int MAX_VALUE_CHARS = 500;
	static final int MAX_NOTE_CHARS = 1_000;
	static final String CITATION_OPENED = "citation_opened";

	public static class NotFoundException extends RuntimeException {

		NotFoundException(String message) {
			super(message);
		}

	}

	/** The attempt is submitted and can no longer change. */
	public static class SubmittedException extends RuntimeException {

		SubmittedException(long id) {
			super("task attempt " + id + " is already submitted");
		}

	}

	/** What the student sees: the attempt and its tutor questions (to restore the chat). */
	public record AttemptView(long id, String taskId, long studentId, TaskAttempt.Status status, String answer,
			Reflections reflections, List<CheckRow> checks, List<TaskAttempt.Question> questions, Instant createdAt,
			Instant updatedAt, Instant submittedAt) {
	}

	public record SaveRequest(String answer, List<CheckRow> checks, Reflections reflections) {
	}

	/** The short summary shown to the student on submit. Professor flags are not in it. */
	public record Summary(long attemptId, TaskAttempt.Status status, Instant submittedAt, int questionsAsked,
			int citationsOpened, int checks, int verified, int notVerified, int mistakesFound, int reflectionsFilled,
			int answerWords) {
	}

	private final JobTaskCatalog catalog;

	private final TaskAttemptStore store;

	private final UsageLedger ledger;

	public TaskAttemptService(JobTaskCatalog catalog, TaskAttemptStore store, UsageLedger ledger) {
		this.catalog = catalog;
		this.store = store;
		this.ledger = ledger;
	}

	public JobTask task(String taskId) {
		return catalog.find(taskId).orElseThrow(() -> new NotFoundException("no task " + taskId));
	}

	public AttemptView create(String taskId, Long requestedStudentId) {
		JobTask task = task(taskId);
		long studentId = requestedStudentId != null ? requestedStudentId : ledger.demoStudentId();
		if (ledger.capFor(studentId).isEmpty()) {
			throw new NotFoundException("no student " + studentId);
		}
		return view(store.create(task.id(), studentId));
	}

	public AttemptView view(long id) {
		TaskAttempt a = attempt(id);
		return new AttemptView(a.id(), a.taskId(), a.studentId(), a.status(), a.answer(), a.reflections(), a.checks(),
				store.questions(id), a.createdAt(), a.updatedAt(), a.submittedAt());
	}

	public AttemptView save(long id, SaveRequest request) {
		TaskAttempt a = open(id);
		JobTask task = task(a.taskId());
		String answer = text(request.answer(), "answer", MAX_ANSWER_CHARS);
		Reflections r = request.reflections() == null ? Reflections.EMPTY : request.reflections();
		Reflections reflections = new Reflections(text(r.aiHelped(), "reflection aiHelped", MAX_REFLECTION_CHARS),
				text(r.checked(), "reflection checked", MAX_REFLECTION_CHARS),
				text(r.nextTime(), "reflection nextTime", MAX_REFLECTION_CHARS));
		List<CheckRow> rows = request.checks() == null ? List.of() : request.checks();
		if (rows.size() > MAX_CHECK_ROWS) {
			throw new IllegalArgumentException("at most " + MAX_CHECK_ROWS + " check rows");
		}
		List<CheckRow> checks = new ArrayList<>();
		for (int i = 0; i < rows.size(); i++) {
			CheckRow c = rows.get(i);
			if (c == null || c.status() == null) {
				throw new IllegalArgumentException("check row " + (i + 1) + ": status is required");
			}
			String checkId = c.checkId() == null || c.checkId().isBlank() ? null : c.checkId().strip();
			if (checkId != null && task.check(checkId).isEmpty()) {
				throw new IllegalArgumentException("check row " + (i + 1) + ": " + checkId + " is not a check of " + task.id());
			}
			checks.add(new CheckRow(checkId, text(c.label(), "check label", MAX_LABEL_CHARS),
					text(c.value(), "check value", MAX_VALUE_CHARS), c.status(), text(c.note(), "check note", MAX_NOTE_CHARS)));
		}
		store.save(id, answer, reflections, checks);
		return view(id);
	}

	/** Logs that the student opened a cited passage. The chunk must have been cited to this attempt. */
	public void citationOpened(long id, long chunkId) {
		open(id);
		boolean cited = store.questions(id).stream()
			.flatMap(q -> q.response().citations().stream())
			.anyMatch(c -> c.chunkId() == chunkId);
		if (!cited) {
			throw new IllegalArgumentException("chunk " + chunkId + " was not cited in this attempt");
		}
		store.addEvent(id, CITATION_OPENED, chunkId);
	}

	/** Checks a tutor question can be linked to the attempt; returns the student it is asked as. */
	public long studentForQuestion(long id, Long requestedStudentId) {
		TaskAttempt a = open(id);
		if (requestedStudentId != null && requestedStudentId != a.studentId()) {
			throw new IllegalArgumentException("task attempt " + id + " belongs to another student");
		}
		return a.studentId();
	}

	public void recordQuestion(long id, String question, TutorResponse response) {
		store.addQuestion(id, question, response);
	}

	public Summary submit(long id) {
		TaskAttempt a = attempt(id);
		if (a.status() == TaskAttempt.Status.DRAFT) {
			store.submit(id);
			a = attempt(id);
		}
		List<CheckRow> c = a.checks();
		long distinctOpened = store.events(id).stream().map(TaskAttempt.Event::chunkId).distinct().count();
		String answer = a.answer().strip();
		return new Summary(id, a.status(), a.submittedAt(), store.questions(id).size(), (int) distinctOpened, c.size(),
				count(c, CheckStatus.VERIFIED), count(c, CheckStatus.NOT_VERIFIED), count(c, CheckStatus.MISTAKE_FOUND),
				a.reflections().filled(), answer.isEmpty() ? 0 : answer.split("\\s+").length);
	}

	public TaskReport report(long id) {
		TaskAttempt a = attempt(id);
		return TaskReport.build(task(a.taskId()), a, store.questions(id), store.events(id));
	}

	private TaskAttempt attempt(long id) {
		return store.find(id).orElseThrow(() -> new NotFoundException("no task attempt " + id));
	}

	private TaskAttempt open(long id) {
		TaskAttempt a = attempt(id);
		if (a.status() == TaskAttempt.Status.SUBMITTED) {
			throw new SubmittedException(id);
		}
		return a;
	}

	private static int count(List<CheckRow> rows, CheckStatus s) {
		return (int) rows.stream().filter(r -> r.status() == s).count();
	}

	private static String text(String value, String field, int max) {
		String v = value == null ? "" : value;
		if (v.length() > max) {
			throw new IllegalArgumentException(field + " is longer than " + String.format(Locale.ROOT, "%,d", max)
					+ " characters");
		}
		return v;
	}

	/** The context header of every chunk cited in the questions (first citation wins). */
	static Map<Long, String> headers(List<TaskAttempt.Question> questions) {
		Map<Long, String> out = new LinkedHashMap<>();
		Set<Long> seen = new LinkedHashSet<>();
		for (TaskAttempt.Question q : questions) {
			for (TutorResponse.Citation c : q.response().citations()) {
				if (seen.add(c.chunkId())) {
					out.put(c.chunkId(), c.contextHeader());
				}
			}
		}
		return out;
	}

}
