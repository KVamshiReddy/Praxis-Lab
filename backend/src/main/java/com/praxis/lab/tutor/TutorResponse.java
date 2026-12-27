package com.praxis.lab.tutor;

import java.math.BigDecimal;
import java.util.List;

public record TutorResponse(Status status, String reason, String answer, List<Citation> citations, Usage usage) {

	public enum Status {
		ANSWERED, ABSTAINED, REFUSED
	}

	public record Citation(int n, Integer registryNo, String title, String section, String contextHeader,
			String snippet) {
	}

	public record Usage(int inputTokens, int outputTokens, BigDecimal costUsd) {

		public static final Usage NONE = new Usage(0, 0, BigDecimal.ZERO.setScale(6));

	}

}
