package com.praxis.lab.tutor;

import static org.assertj.core.api.Assertions.assertThat;

import java.math.BigDecimal;

import org.junit.jupiter.api.Test;

class ModelPricingTest {

	final ModelPricing pricing = new ModelPricing(new BigDecimal("3.00"), new BigDecimal("15.00"));

	@Test
	void costIsInputPlusOutputAtPerMillionPrices() {
		// 1,200 * $3/M + 150 * $15/M = 0.0036 + 0.00225
		assertThat(pricing.cost(1200, 150)).isEqualByComparingTo("0.005850");
		assertThat(pricing.cost(1_000_000, 1_000_000)).isEqualByComparingTo("18.000000");
		assertThat(pricing.cost(0, 0)).isEqualByComparingTo("0");
	}

	@Test
	void tinyCostsRoundUpToTheLogScale() {
		assertThat(pricing.cost(1, 0)).isEqualTo(new BigDecimal("0.000003"));
		assertThat(new ModelPricing(new BigDecimal("0.25"), BigDecimal.ONE).cost(1, 0)).isEqualTo(new BigDecimal("0.000001"));
	}

}
