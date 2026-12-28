package com.praxis.lab.jobtask;

import java.util.List;
import java.util.Optional;

/** One "Do the job with AI" task from config/job-tasks.yml. */
public record JobTask(String id, String title, String brief, List<String> companies, List<Check> checks,
		List<Trap> traps) {

	/**
	 * What the professor expects. A figure has number and unit (million, usd or percent); a fact has expected text.
	 */
	public record Check(String id, String label, String number, String unit, String expected, String sourceNote) {

		public boolean isFigure() {
			return number != null;
		}

		/** The expected value as shown in the report. */
		public String expectedText() {
			if (!isFigure()) {
				return expected;
			}
			return switch (unit) {
				case "million" -> "$" + number + " million";
				case "usd" -> "$" + number;
				case "percent" -> number + "%";
				default -> number;
			};
		}

	}

	/** Something a careful student should notice. keywords: a simple check for whether it was mentioned. */
	public record Trap(String text, String notice, List<String> keywords) {
	}

	public Optional<Check> check(String checkId) {
		return checks.stream().filter(c -> c.id().equals(checkId)).findFirst();
	}

}
