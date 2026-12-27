package com.praxis.lab.tutor;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

class AdviceFilterTest {

	@ParameterizedTest
	@ValueSource(strings = { "Should I buy Apple stock?", "should i sell?", "Can we hold Walmart through the dip?",
			"Is now a good time to buy JPMorgan?", "Is Apple stock a good buy?", "Is MSFT worth buying?",
			"What's the price target for Walmart?", "Is P&G undervalued?", "Will the stock go up after earnings?",
			"Is Apple's share price going to fall?", "Which stock is the best investment?", "Top 5 stocks for 2027?",
			"How should I invest my portfolio?", "Buy AAPL shares?", "Would you short Microsoft?",
			"What's Apple's buy rating?", "Predict Walmart's stock price next year",
			"You should buy Apple stock now [3].", "We recommend selling the shares [1].", "Investors should hold [2]." })
	void refused(String q) {
		assertThat(AdviceFilter.isAdviceRequest(q)).as(q).isTrue();
	}

	@ParameterizedTest
	@ValueSource(strings = { "What are Apple's main risk factors?", "What does Walmart sell?",
			"How many shares did Apple buy back in 2026?", "How much did Apple spend on share buybacks?",
			"How does P&G manage foreign currency risk?", "What are JPMorgan's held-to-maturity securities?",
			"How much did Walmart's net sales grow this quarter?", "How do I read a 10-K?",
			"What does Microsoft say about competition?", "What is a price-earnings ratio?",
			"Compare Apple and Microsoft risk factors" })
	void allowed(String q) {
		assertThat(AdviceFilter.match(q)).as(q).isEmpty();
	}

}
