package com.praxis.lab.retrieval;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.Test;

class QueryTermsTest {

	@Test
	void dropsQuestionAndStopWords() {
		assertThat(QueryTerms.of("What are the main risk factors?").text()).isEqualTo("risk factors");
		assertThat(QueryTerms.of("How much did net sales grow this quarter?").text()).isEqualTo("net sales grow");
		assertThat(QueryTerms.of("What does the company say about competition?").text()).isEqualTo("company competition");
	}

	@Test
	void keepsNumbersYearsFormsAndFinanceTerms() {
		assertThat(QueryTerms.of("What was 2025 EPS in the 10-K?").terms()).containsExactly("2025", "EPS", "10-K");
		assertThat(QueryTerms.of("Is operating margin above 30%?").terms())
			.containsExactly("operating", "margin", "above", "30%");
		assertThat(QueryTerms.of("the company's long-term debt").terms()).containsExactly("company", "long-term", "debt");
	}

	@Test
	void periodWordsAreStopWords() {
		assertThat(QueryTerms.of("Apple net sales fiscal 2026").terms()).containsExactly("Apple", "net", "sales", "2026");
		assertThat(QueryTerms.of("annual revenue this quarter, last year").terms()).containsExactly("revenue", "last");
	}

	@Test
	void fallsBackToOriginalWhenNothingIsLeft() {
		QueryTerms t = QueryTerms.of("What is it?");
		assertThat(t.terms()).isEmpty();
		assertThat(t.text()).isEqualTo("What is it?");
	}

}
