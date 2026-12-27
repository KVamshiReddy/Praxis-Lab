package com.praxis.lab.tutor;

import java.math.BigDecimal;
import java.util.Optional;

/** Students' cost caps and the usage_logs table (CLAUDE.md rule 3). */
public interface UsageLedger {

	/** The student's cost cap in USD, or empty if there is no such student. */
	Optional<BigDecimal> capFor(long studentId);

	/** Total cost logged for the student so far. */
	BigDecimal spent(long studentId);

	void log(long studentId, String action, int tokens, BigDecimal cost);

	/** The seeded demo student used when a request names no student. */
	long demoStudentId();

	/** A seeded student by email, e.g. the gold runner's. */
	Optional<Long> seededStudentId(String email);

}
