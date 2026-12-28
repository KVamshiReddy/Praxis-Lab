package com.praxis.lab.tutor;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.junit.jupiter.api.Test;

import com.praxis.lab.tutor.ArithmeticCheck.Problem;

class ArithmeticCheckTest {

	static final String DEPOSITS = "Deposits (included $20,930 and $33,768 at fair value) | 2025 | $2,559,320\n"
			+ "Deposits (included $20,930 and $33,768 at fair value) | 2024 | $2,406,032";

	@Test
	void correctDifferenceWithInputsFromThePassagesPasses() {
		assertThat(ArithmeticCheck.check("Deposits rose by $153,288 million: 2,559,320 - 2,406,032 = 153,288 [1].", true,
				DEPOSITS)).isEqualTo(Problem.NONE);
		// Units and dollar signs in the equation are fine.
		assertThat(ArithmeticCheck.check("$2,559,320 million − $2,406,032 million = $153,288 million [1].", true, DEPOSITS))
			.isEqualTo(Problem.NONE);
	}

	@Test
	void wrongResultIsCaught() {
		// The held-out failure: 149,869 is not 2,559,320 - 2,406,032.
		assertThat(ArithmeticCheck.check("2,559,320 - 2,406,032 = 149,869 [1].", true, DEPOSITS))
			.isEqualTo(Problem.WRONG_ARITHMETIC);
	}

	@Test
	void inputsMustAppearInTheCitedPassages() {
		assertThat(ArithmeticCheck.check("2,559,320 - 2,409,451 = 149,869 [1].", true, DEPOSITS))
			.isEqualTo(Problem.INPUT_NOT_IN_PASSAGES);
	}

	@Test
	void aComputedAnswerMustShowItsCalculation() {
		assertThat(ArithmeticCheck.check("Deposits increased by $153,288 million [1].", true, DEPOSITS))
			.isEqualTo(Problem.NO_CALCULATION);
		// A lookup answer needs no calculation.
		assertThat(ArithmeticCheck.check("Deposits were $2,559,320 million [1].", false, DEPOSITS)).isEqualTo(Problem.NONE);
	}

	@Test
	void percentsAndRatiosAtThePrecisionShown() {
		String apple = "Gross margin | 2026 | 233,602\nTotal net sales | 2026 | 478,834\nTotal net sales | 2025 | 416,161";
		assertThat(ArithmeticCheck.check("233,602 / 478,834 × 100 = 48.8% [1].", true, apple)).isEqualTo(Problem.NONE);
		assertThat(ArithmeticCheck.check("233,602 / 478,834 = 48.79% [1].", true, apple)).isEqualTo(Problem.NONE);
		assertThat(ArithmeticCheck.check("(478,834 - 416,161) / 416,161 * 100 = 15.1% [1].", true, apple))
			.isEqualTo(Problem.NONE);
		assertThat(ArithmeticCheck.check("233,602 / 478,834 × 100 = 47.8% [1].", true, apple))
			.isEqualTo(Problem.WRONG_ARITHMETIC);
		// Truncated to one decimal (48.78 -> 48.7) is within one unit of the last decimal shown.
		assertThat(ArithmeticCheck.check("233,602 / 478,834 × 100 = 48.7% [1].", true, apple)).isEqualTo(Problem.NONE);
	}

	@Test
	void aYearBeforeTheEquationIsNotTakenAsAnInput() {
		String text = "Total net sales | 2026 | 478,834\nTotal net sales | 2025 | 416,161";
		assertThat(ArithmeticCheck.check("In fiscal 2026, 478,834 - 416,161 = 62,673 [1].", true, text))
			.isEqualTo(Problem.NONE);
	}

	@ParameterizedTest
	@ValueSource(strings = { "How much did Apple's net sales grow from 2025 to 2026?",
			"By what percent did Microsoft's total revenue grow from fiscal 2025 to fiscal 2026?",
			"Compare Apple's and Microsoft's net income for fiscal 2026. Which was higher, and by how much?",
			"What was Apple's net income as a percentage of total net sales in fiscal 2026?",
			"What share of Walmart's consolidated net sales came from the Walmart U.S. segment?",
			"What was Microsoft's operating margin, operating income divided by revenue, in fiscal 2026?" })
	void computationQuestions(String q) {
		assertThat(ArithmeticCheck.isComputationQuestion(q)).as(q).isTrue();
	}

	@ParameterizedTest
	@ValueSource(strings = { "What were Apple's total net sales in fiscal 2026?",
			"Which of the five companies had the highest total revenue in its latest fiscal year, and how much was it?",
			"What are Apple's main risk factors?", "Why did Apple's net sales fall in 2026?" })
	void lookupQuestions(String q) {
		assertThat(ArithmeticCheck.isComputationQuestion(q)).as(q).isFalse();
	}

	@Test
	void anEquationInsideParenthesesIsRead() {
		String apple = "Net income | 2026 | 132,175\nTotal net sales | 2026 | 478,834";
		assertThat(ArithmeticCheck.check("The margin was 27.6% [1] (132,175 / 478,834 * 100 = 27.6%).", true, apple))
			.isEqualTo(Problem.NONE);
		assertThat(ArithmeticCheck.balanced("(132,175 / 478,834 * 100")).isEqualTo("132,175 / 478,834 * 100");
		assertThat(ArithmeticCheck.balanced("(478,834 - 416,161) / 416,161")).isEqualTo("(478,834 - 416,161) / 416,161");
	}

	@Test
	void anEarlierStepsResultCanBeALaterStepsInput() {
		String msft = "Total revenue | 2026 | 331,839\nTotal revenue | 2025 | 281,724";
		assertThat(ArithmeticCheck.check("331,839 - 281,724 = 50,115; 50,115 / 281,724 * 100 = 17.8% [2]", true, msft))
			.isEqualTo(Problem.NONE);
		// A wrong first step is still caught.
		assertThat(ArithmeticCheck.check("331,839 - 281,724 = 50,000; 50,000 / 281,724 * 100 = 17.7% [2]", true, msft))
			.isEqualTo(Problem.WRONG_ARITHMETIC);
	}

}
