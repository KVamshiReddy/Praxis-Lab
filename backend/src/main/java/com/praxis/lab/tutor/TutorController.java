package com.praxis.lab.tutor;

import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.server.ResponseStatusException;

@RestController
public class TutorController {

	static final int MAX_QUESTION_CHARS = 1000;

	/** studentId may be omitted for now; the seeded demo student is used. */
	public record AskRequest(Long studentId, String question) {
	}

	private final TutorService tutor;

	public TutorController(TutorService tutor) {
		this.tutor = tutor;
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
		try {
			return tutor.ask(request.studentId(), request.question());
		}
		catch (TutorService.UnknownStudentException e) {
			throw new ResponseStatusException(HttpStatus.NOT_FOUND, e.getMessage(), e);
		}
		catch (TutorService.ModelUnavailableException e) {
			throw new ResponseStatusException(HttpStatus.SERVICE_UNAVAILABLE, "the tutor model is unavailable", e);
		}
	}

}
