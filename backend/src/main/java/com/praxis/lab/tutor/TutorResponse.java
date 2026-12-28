package com.praxis.lab.tutor;

import java.math.BigDecimal;
import java.util.List;

public record TutorResponse(Status status, String reason, String answer, List<Citation> citations, Usage usage) {

	public enum Status {
		ANSWERED, ABSTAINED, REFUSED
	}

	/**
	 * snippet: the first 240 characters, whitespace collapsed. text: the full passage with its line breaks kept (one
	 * table row per line), cut at 4,000 characters with "..." added.
	 */
	public record Citation(int n, Integer registryNo, String title, String section, String contextHeader,
			String snippet, String text) {
	}

	public record Usage(int inputTokens, int outputTokens, BigDecimal costUsd) {

		public static final Usage NONE = new Usage(0, 0, BigDecimal.ZERO.setScale(6));

	}

}
