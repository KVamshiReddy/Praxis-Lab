package com.praxis.lab.jobtask;

import java.time.Instant;
import java.util.List;

import com.praxis.lab.tutor.TutorResponse;

/** A student's attempt at a job task, as stored. */
public record TaskAttempt(long id, String taskId, long studentId, Status status, String answer,
		Reflections reflections, List<CheckRow> checks, Instant createdAt, Instant updatedAt, Instant submittedAt) {

	public enum Status {
		DRAFT, SUBMITTED
	}

	public enum CheckStatus {
		VERIFIED, NOT_VERIFIED, MISTAKE_FOUND
	}

	/** One row of the student's check table. checkId links it to a task check; null means "Other". */
	public record CheckRow(String checkId, String label, String value, CheckStatus status, String note) {
	}

	/** The three reflection boxes, at most 1,500 characters each. */
	public record Reflections(String aiHelped, String checked, String nextTime) {

		public static final Reflections EMPTY = new Reflections("", "", "");

		public int filled() {
			int n = 0;
			for (String s : List.of(aiHelped, checked, nextTime)) {
				n += s == null || s.isBlank() ? 0 : 1;
			}
			return n;
		}

	}

	/** A tutor question asked for this attempt, with the reply exactly as the student saw it. */
	public record Question(long id, String question, TutorResponse response, Instant askedAt) {
	}

	/** The student opened a cited passage. */
	public record Event(String kind, long chunkId, Instant occurredAt) {
	}

}
