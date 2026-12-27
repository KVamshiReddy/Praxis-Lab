package com.praxis.lab.tutor;

import java.math.BigDecimal;
import java.math.RoundingMode;

/** USD per million input and output tokens, from application.yml. */
public record ModelPricing(BigDecimal inputUsdPerMillion, BigDecimal outputUsdPerMillion) {

	private static final BigDecimal MILLION = BigDecimal.valueOf(1_000_000);

	/** Cost rounded up to 6 decimals (the usage_logs.cost scale), so tiny calls never round to zero. */
	public BigDecimal cost(int inputTokens, int outputTokens) {
		return inputUsdPerMillion.multiply(BigDecimal.valueOf(inputTokens))
			.add(outputUsdPerMillion.multiply(BigDecimal.valueOf(outputTokens)))
			.divide(MILLION, 6, RoundingMode.UP);
	}

}
