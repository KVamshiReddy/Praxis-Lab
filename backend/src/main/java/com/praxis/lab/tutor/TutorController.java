package com.praxis.lab.tutor;

import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.server.ResponseStatusException;

import com.praxis.lab.jobtask.TaskAttemptService;

@RestController
public class TutorController {

	static final int MAX_QUESTION_CHARS = 1000;

	/**
	 * studentId may be omitted for now; the seeded demo student is used. taskAttemptId, if given, links the question
	 * and its reply to a job task attempt, asked as that attempt's student.
	 */
	public record AskRequest(Long studentId, String question, Long taskAttemptId) {
	}

	private final TutorService tutor;

	private final TaskAttemptService attempts;

	public TutorController(TutorService tutor, TaskAttemptService attempts) {
		this.tutor = tutor;
		this.attempts = attempts;
	}

	@PostMapping("/api/tutor/ask")
	public TutorResponse ask(@RequestBody AskRequest request) {
		if (request.question() == null || request.question().isBlank()) {
			throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "question is required");
		}
		if (request.question().length() > MAX_QUESTION_CHARS) {
			throw new ResponseStatusException(HttpStatus.BAD_REQUEST,
					"question is longer than " + MAX_QUESTION_CHARS + " characters");
		}
		Long studentId = request.studentId();
		if (request.taskAttemptId() != null) {
			try {
				studentId = attempts.studentForQuestion(request.taskAttemptId(), request.studentId());
			}
			catch (TaskAttemptService.NotFoundException e) {
				throw new ResponseStatusException(HttpStatus.NOT_FOUND, e.getMessage(), e);
			}
			catch (TaskAttemptService.SubmittedException e) {
				throw new ResponseStatusException(HttpStatus.CONFLICT, e.getMessage(), e);
			}
			catch (IllegalArgumentException e) {
				throw new ResponseStatusException(HttpStatus.BAD_REQUEST, e.getMessage(), e);
			}
		}
		try {
			TutorResponse response = tutor.ask(studentId, request.question());
			if (request.taskAttemptId() != null) {
				attempts.recordQuestion(request.taskAttemptId(), request.question(), response);
			}
			return response;
		}
		catch (TutorService.UnknownStudentException e) {
			throw new ResponseStatusException(HttpStatus.NOT_FOUND, e.getMessage(), e);
		}
		catch (TutorService.ModelUnavailableException e) {
			throw new ResponseStatusException(HttpStatus.SERVICE_UNAVAILABLE, "the tutor model is unavailable", e);
		}
	}

}
