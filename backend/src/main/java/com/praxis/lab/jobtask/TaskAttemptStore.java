package com.praxis.lab.jobtask;

import java.util.List;
import java.util.Optional;

import com.praxis.lab.tutor.TutorResponse;

/** Storage for task attempts; Postgres in the app, in memory in tests. */
public interface TaskAttemptStore {

	long create(String taskId, long studentId);

	Optional<TaskAttempt> find(long id);

	/** Replaces the answer, reflections and every check row. */
	void save(long id, String answer, TaskAttempt.Reflections reflections, List<TaskAttempt.CheckRow> checks);

	void submit(long id);

	long addQuestion(long attemptId, String question, TutorResponse response);

	List<TaskAttempt.Question> questions(long attemptId);

	void addEvent(long attemptId, String kind, long chunkId);

	List<TaskAttempt.Event> events(long attemptId);

}
