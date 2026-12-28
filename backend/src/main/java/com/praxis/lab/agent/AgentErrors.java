package com.praxis.lab.agent;

import java.math.BigDecimal;
import java.util.LinkedHashMap;
import java.util.Map;

import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;

import com.praxis.lab.tutor.TutorService;

/** Error bodies for the Agent Lab and professor endpoints: {"error": "..."} plus details where useful. */
@RestControllerAdvice(assignableTypes = { AgentController.class, ProfessorController.class })
public class AgentErrors {

	public static class NotFoundException extends RuntimeException {

		public NotFoundException(String message) {
			super(message);
		}

	}

	/** The request is valid but conflicts with the current state (a run in progress, a run not finished). */
	public static class ConflictException extends RuntimeException {

		public ConflictException(String message) {
			super(message);
		}

	}

	/** A run that could pass the student's cost cap is not started. runId: the REFUSED_CAP run recorded. */
	public static class CapExceededException extends RuntimeException {

		final long runId;

		final BigDecimal estimatedMaxUsd;

		final BigDecimal remainingUsd;

		public CapExceededException(String message, long runId, BigDecimal estimatedMaxUsd, BigDecimal remainingUsd) {
			super(message);
			this.runId = runId;
			this.estimatedMaxUsd = estimatedMaxUsd;
			this.remainingUsd = remainingUsd;
		}

	}

	@ExceptionHandler({ NotFoundException.class, TutorService.UnknownStudentException.class })
	ResponseEntity<Map<String, Object>> notFound(RuntimeException e) {
		return body(HttpStatus.NOT_FOUND, e.getMessage());
	}

	@ExceptionHandler(IllegalArgumentException.class)
	ResponseEntity<Map<String, Object>> badRequest(RuntimeException e) {
		return body(HttpStatus.BAD_REQUEST, e.getMessage());
	}

	@ExceptionHandler({ org.springframework.http.converter.HttpMessageNotReadableException.class,
			org.springframework.web.method.annotation.MethodArgumentTypeMismatchException.class,
			org.springframework.web.bind.MissingServletRequestParameterException.class })
	ResponseEntity<Map<String, Object>> unreadable(Exception e) {
		return body(HttpStatus.BAD_REQUEST, "The request has a missing or invalid value. Check field names and "
				+ "values such as kind (OWN or HELDOUT), expectation (ANSWER, ABSTAIN or REFUSE) and answerStyle "
				+ "(SHORT, DETAILED or BULLETS).");
	}

	@ExceptionHandler(ConflictException.class)
	ResponseEntity<Map<String, Object>> conflict(RuntimeException e) {
		return body(HttpStatus.CONFLICT, e.getMessage());
	}

	@ExceptionHandler(CapExceededException.class)
	ResponseEntity<Map<String, Object>> cap(CapExceededException e) {
		ResponseEntity<Map<String, Object>> r = body(HttpStatus.CONFLICT, e.getMessage());
		r.getBody().put("code", "COST_CAP");
		r.getBody().put("runId", e.runId);
		r.getBody().put("estimatedMaxUsd", e.estimatedMaxUsd);
		r.getBody().put("remainingUsd", e.remainingUsd);
		return r;
	}

	@ExceptionHandler(TutorService.ModelUnavailableException.class)
	ResponseEntity<Map<String, Object>> model(RuntimeException e) {
		return body(HttpStatus.SERVICE_UNAVAILABLE, "The model is unavailable. Try again later.");
	}

	private static ResponseEntity<Map<String, Object>> body(HttpStatus status, String message) {
		Map<String, Object> m = new LinkedHashMap<>();
		m.put("error", message);
		return ResponseEntity.status(status).body(m);
	}

}
