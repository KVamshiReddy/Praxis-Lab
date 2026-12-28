package com.praxis.lab.tutor;

import java.math.BigDecimal;
import java.math.RoundingMode;

import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.server.ResponseStatusException;

/** How much of a student's cost cap is used, from usage_logs (CLAUDE.md rule 3). */
@RestController
public class StudentUsageController {

	/** Amounts in USD. remainingUsd is never below zero. */
	public record StudentUsage(long studentId, BigDecimal usedUsd, BigDecimal capUsd, BigDecimal remainingUsd) {
	}

	private final UsageLedger ledger;

	public StudentUsageController(UsageLedger ledger) {
		this.ledger = ledger;
	}

	/** {@code id} is a student id, or "demo" for the seeded demo student the tutor uses when none is given. */
	@GetMapping("/api/students/{id}/usage")
	public StudentUsage usage(@PathVariable String id) {
		long studentId;
		if ("demo".equalsIgnoreCase(id)) {
			studentId = ledger.demoStudentId();
		}
		else {
			try {
				studentId = Long.parseLong(id);
			}
			catch (NumberFormatException e) {
				throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "student id must be a number or 'demo'");
			}
		}
		BigDecimal cap = ledger.capFor(studentId)
			.orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "no student " + studentId));
		BigDecimal used = ledger.spent(studentId).setScale(6, RoundingMode.HALF_UP);
		return new StudentUsage(studentId, used, cap, cap.subtract(used).max(BigDecimal.ZERO));
	}

}
