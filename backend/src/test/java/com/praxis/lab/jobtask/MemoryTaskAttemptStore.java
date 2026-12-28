package com.praxis.lab.jobtask;

import java.time.Instant;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;

import com.praxis.lab.tutor.TutorResponse;

/** In-memory TaskAttemptStore for tests. */
class MemoryTaskAttemptStore implements TaskAttemptStore {

	final Map<Long, TaskAttempt> attempts = new HashMap<>();
	final Map<Long, List<TaskAttempt.Question>> questions = new HashMap<>();
	final Map<Long, List<TaskAttempt.Event>> events = new HashMap<>();
	private long nextId = 1;
	private long nextQuestionId = 1;

	@Override
	public long create(String taskId, long studentId) {
		long id = nextId++;
		Instant now = Instant.now();
		attempts.put(id, new TaskAttempt(id, taskId, studentId, TaskAttempt.Status.DRAFT, "",
				TaskAttempt.Reflections.EMPTY, List.of(), now, now, null));
		return id;
	}

	@Override
	public Optional<TaskAttempt> find(long id) {
		return Optional.ofNullable(attempts.get(id));
	}

	@Override
	public void save(long id, String answer, TaskAttempt.Reflections r, List<TaskAttempt.CheckRow> checks) {
		TaskAttempt a = attempts.get(id);
		attempts.put(id, new TaskAttempt(id, a.taskId(), a.studentId(), a.status(), answer, r, List.copyOf(checks),
				a.createdAt(), Instant.now(), a.submittedAt()));
	}

	@Override
	public void submit(long id) {
		TaskAttempt a = attempts.get(id);
		attempts.put(id, new TaskAttempt(id, a.taskId(), a.studentId(), TaskAttempt.Status.SUBMITTED, a.answer(),
				a.reflections(), a.checks(), a.createdAt(), Instant.now(), Instant.now()));
	}

	@Override
	public long addQuestion(long attemptId, String question, TutorResponse response) {
		long qid = nextQuestionId++;
		questions.computeIfAbsent(attemptId, k -> new ArrayList<>())
			.add(new TaskAttempt.Question(qid, question, response, Instant.now()));
		return qid;
	}

	@Override
	public List<TaskAttempt.Question> questions(long attemptId) {
		return questions.getOrDefault(attemptId, List.of());
	}

	@Override
	public void addEvent(long attemptId, String kind, long chunkId) {
		events.computeIfAbsent(attemptId, k -> new ArrayList<>()).add(new TaskAttempt.Event(kind, chunkId, Instant.now()));
	}

	@Override
	public List<TaskAttempt.Event> events(long attemptId) {
		return events.getOrDefault(attemptId, List.of());
	}

}
