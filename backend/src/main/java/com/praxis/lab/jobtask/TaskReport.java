package com.praxis.lab.jobtask;

import java.time.Instant;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.Set;

import com.praxis.lab.jobtask.TaskAttempt.CheckRow;
import com.praxis.lab.jobtask.TaskAttempt.CheckStatus;
import com.praxis.lab.tutor.TutorResponse;

/**
 * The professor's view of an attempt: questions asked, citations opened, each check with the student's status and
 * the expected value, and flags. FLAG marks something to look at; HINT is a simple keyword check, not a grade.
 */
public record TaskReport(long attemptId, String taskId, String taskTitle, long studentId, TaskAttempt.Status status,
		Instant submittedAt, String answer, TaskAttempt.Reflections reflections, List<QuestionLine> questions,
		List<OpenedLine> citationsOpened, List<CheckLine> checks, List<String> checksNotAddressed,
		List<TrapLine> traps, List<Flag> flags) {

	public static final String SOURCE_NOT_OPENED = "marked verified but source never opened";

	public static final String VALUE_MISMATCH = "marked verified but value does not match the source";

	public static final String TRAP_NOT_MENTIONED = "trap not mentioned in the answer or notes";

	public enum Severity {
		FLAG, HINT
	}

	public record QuestionLine(String question, TutorResponse.Status status, String reason, Instant askedAt,
			List<CitationLine> citations) {
	}

	public record CitationLine(int n, long chunkId, String contextHeader, boolean opened) {
	}

	public record OpenedLine(long chunkId, String contextHeader, Instant openedAt) {
	}

	/** expected and sourceNote are null for a row the student marked "Other". */
	public record CheckLine(int position, String checkId, String label, String expected, String sourceNote,
			String value, CheckStatus status, String note, List<String> flags) {
	}

	public record TrapLine(String text, String notice, boolean mentioned) {
	}

	/** checkPosition: the check row (from 1) the flag is about, or null. */
	public record Flag(String kind, Severity severity, String message, Integer checkPosition) {
	}

	static TaskReport build(JobTask task, TaskAttempt a, List<TaskAttempt.Question> questions,
			List<TaskAttempt.Event> events) {
		Set<Long> openedIds = new HashSet<>();
		for (TaskAttempt.Event e : events) {
			openedIds.add(e.chunkId());
		}
		Map<Long, String> headers = TaskAttemptService.headers(questions);
		List<String> openedTexts = new ArrayList<>();
		Set<Long> textSeen = new HashSet<>();
		for (TaskAttempt.Question q : questions) {
			for (TutorResponse.Citation c : q.response().citations()) {
				if (openedIds.contains(c.chunkId()) && textSeen.add(c.chunkId())) {
					openedTexts.add(c.text());
				}
			}
		}

		List<QuestionLine> questionLines = questions.stream()
			.map(q -> new QuestionLine(q.question(), q.response().status(), q.response().reason(), q.askedAt(),
					q.response().citations().stream()
						.map(c -> new CitationLine(c.n(), c.chunkId(), c.contextHeader(), openedIds.contains(c.chunkId())))
						.toList()))
			.toList();
		List<OpenedLine> opened = events.stream()
			.map(e -> new OpenedLine(e.chunkId(), headers.get(e.chunkId()), e.occurredAt()))
			.toList();

		List<Flag> flags = new ArrayList<>();
		List<CheckLine> checkLines = new ArrayList<>();
		Set<String> addressed = new HashSet<>();
		for (int i = 0; i < a.checks().size(); i++) {
			CheckRow row = a.checks().get(i);
			int position = i + 1;
			Optional<JobTask.Check> check = row.checkId() == null ? Optional.empty() : task.check(row.checkId());
			check.ifPresent(c -> addressed.add(c.id()));
			List<String> rowFlags = new ArrayList<>();
			if (row.status() == CheckStatus.VERIFIED) {
				if (!sourceOpened(row, check, openedTexts)) {
					rowFlags.add(SOURCE_NOT_OPENED);
				}
				if (check.isPresent() && check.get().isFigure()
						&& !Figures.matches(row.value(), check.get().number(), check.get().unit())) {
					rowFlags.add(VALUE_MISMATCH);
				}
			}
			for (String f : rowFlags) {
				flags.add(new Flag(SOURCE_NOT_OPENED.equals(f) ? "SOURCE_NOT_OPENED" : "VALUE_MISMATCH", Severity.FLAG,
						"Row " + position + " (" + label(row, check) + "): " + f, position));
			}
			checkLines.add(new CheckLine(position, row.checkId(), label(row, check),
					check.map(JobTask.Check::expectedText).orElse(null), check.map(JobTask.Check::sourceNote).orElse(null),
					row.value(), row.status(), row.note(), rowFlags));
		}

		String written = writtenText(a).toLowerCase(Locale.ROOT);
		List<TrapLine> traps = new ArrayList<>();
		for (JobTask.Trap t : task.traps()) {
			boolean mentioned = t.keywords().stream().anyMatch(k -> written.contains(normalize(k).toLowerCase(Locale.ROOT)));
			traps.add(new TrapLine(t.text(), t.notice(), mentioned));
			if (!mentioned) {
				flags.add(new Flag("TRAP_NOT_MENTIONED", Severity.HINT,
						TRAP_NOT_MENTIONED + " (keyword check only): " + t.text(), null));
			}
		}
		List<String> notAddressed = task.checks().stream().filter(c -> !addressed.contains(c.id()))
			.map(JobTask.Check::label).toList();

		return new TaskReport(a.id(), task.id(), task.title(), a.studentId(), a.status(), a.submittedAt(), a.answer(),
				a.reflections(), questionLines, opened, checkLines, notAddressed, traps, flags);
	}

	/**
	 * A verified figure must appear in a passage the student opened. A percent is computed, so any opened passage
	 * counts; so does any opened passage for a value with no figure (a fact).
	 */
	private static boolean sourceOpened(CheckRow row, Optional<JobTask.Check> check, List<String> openedTexts) {
		if (openedTexts.isEmpty()) {
			return false;
		}
		boolean computed = row.value().contains("%") || check.map(c -> "percent".equals(c.unit())).orElse(false);
		if (computed || Figures.significant(row.value()).isEmpty()) {
			return true;
		}
		return openedTexts.stream().anyMatch(t -> Figures.appearsIn(row.value(), t));
	}

	private static String label(CheckRow row, Optional<JobTask.Check> check) {
		return row.label() != null && !row.label().isBlank() ? row.label() : check.map(JobTask.Check::label).orElse("Other");
	}

	/** The answer, check rows and reflections: where a trap may be mentioned. */
	private static String writtenText(TaskAttempt a) {
		StringBuilder sb = new StringBuilder(a.answer()).append('\n');
		for (CheckRow r : a.checks()) {
			sb.append(r.label()).append(' ').append(r.value()).append(' ').append(r.note()).append('\n');
		}
		TaskAttempt.Reflections r = a.reflections();
		sb.append(r.aiHelped()).append('\n').append(r.checked()).append('\n').append(r.nextTime());
		return normalize(sb.toString());
	}

	private static String normalize(String s) {
		return s.replace('\u2019', '\'').replace('\u2018', '\'').replaceAll("\\s+", " ");
	}

}
