package com.praxis.lab.retrieval;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.List;
import java.util.regex.Pattern;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

class NumberQuestionTest {

	@ParameterizedTest
	@ValueSource(strings = { "net sales fiscal 2026", "How much did net sales grow?", "total revenues",
			"What was net income?", "revenue in billions", "net income in dollars", "cash of $5 million" })
	void boosted(String q) {
		assertThat(PostgresFullTextRetriever.isNumberQuestion(q)).as(q).isTrue();
	}

	@ParameterizedTest
	@ValueSource(strings = { "risk factors", "How does P&G manage foreign currency risk?", "competition",
			"What are the credit risks?", "10-K" })
	void notBoosted(String q) {
		assertThat(PostgresFullTextRetriever.isNumberQuestion(q)).as(q).isFalse();
	}

	@Test
	void figureRowRegexMatchesTheMeasureAndYearRow() {
		String re = PostgresFullTextRetriever.figureRowRegex(
				List.of(List.of("net sales", "total net sales"), List.of("2026")));
		// Java regex is close enough to Postgres ARE for these patterns, apart from \m \M word boundaries.
		Pattern p = Pattern.compile(re.replace("\\m", "\\b").replace("\\M", "\\b"), Pattern.CASE_INSENSITIVE);
		assertThat(p.matcher("Table: X\nTotal net sales | Years Ended September 26, 2026 | 478,834").find()).isTrue();
		assertThat(p.matcher("x\nNET SALES | 2026 | $87,032").find()).isTrue();
		assertThat(p.matcher("x\nTotal net sales | Years Ended September 27, 2025 | 416,161").find()).isFalse();
		assertThat(p.matcher("Net sales increased 15% in 2026 to 478,834").find()).isFalse();
	}

	@Test
	void figureRowRegexUsesSynonymsAndSkipsNumberWords() {
		String re = PostgresFullTextRetriever.figureRowRegex(List.of(List.of("how"), List.of("much"),
				List.of("revenues", "net sales")));
		Pattern p = Pattern.compile(re, Pattern.CASE_INSENSITIVE);
		assertThat(p.matcher("x\nTotal revenue | 2026 | 331,839").find()).isTrue();
		assertThat(p.matcher("x\nNet sales | 2026 | $706,413").find()).isTrue();
		assertThat(PostgresFullTextRetriever.figureRowRegex(List.of(List.of("2026")))).isNull();
	}

	@Test
	void changeWordsAreNotPartOfTheMeasure() {
		List<List<String>> groups = List.of(List.of("net sales", "total net sales"), List.of("grow", "increase", "increased"),
				List.of("2025"), List.of("2026"));
		Pattern p = Pattern.compile(PostgresFullTextRetriever.figureRowRegex(groups).replace("\\m", "\\b").replace("\\M", "\\b"),
				Pattern.CASE_INSENSITIVE);
		assertThat(p.matcher("x\nTotal net sales | Years Ended September 27, 2025 | 416,161").find()).isTrue();
		assertThat(PostgresFullTextRetriever.withoutChangeWords(groups)).containsExactly(
				List.of("net sales", "total net sales"), List.of("2025"), List.of("2026"));
		assertThat(PostgresFullTextRetriever.withoutChangeWords(List.of(List.of("growth")))).containsExactly(List.of("growth"));
	}

	@ParameterizedTest
	@ValueSource(strings = { "net sales third quarter 2026", "three months ended June 27, 2026", "Q3 revenue",
			"risk factors in the latest quarterly report", "the 10-Q" })
	void quarterQuestions(String q) {
		assertThat(PostgresFullTextRetriever.isQuarterQuestion(q)).as(q).isTrue();
	}

	@ParameterizedTest
	@ValueSource(strings = { "main risk factors", "net sales fiscal 2026", "total assets at December 31, 2025" })
	void annualQuestions(String q) {
		assertThat(PostgresFullTextRetriever.isQuarterQuestion(q)).as(q).isFalse();
	}

	@Test
	void comparisonWordsAreLeftOutOfTheFigureQuery() {
		assertThat(PostgresFullTextRetriever.withoutChangeWords(List.of(List.of("net"), List.of("income"), List.of("2026"),
				List.of("higher")))).containsExactly(List.of("net"), List.of("income"), List.of("2026"));
	}

	@Test
	void datesAreNotPartOfTheMeasureAndFootnoteMarksAreAllowed() {
		String regex = PostgresFullTextRetriever.figureRowRegex(
				List.of(List.of("total"), List.of("assets"), List.of("December"), List.of("31"), List.of("2025")));
		java.util.regex.Pattern row = java.util.regex.Pattern.compile(regex.replace("\\m", "\\b").replace("\\M", "\\b"),
				java.util.regex.Pattern.CASE_INSENSITIVE);
		assertThat(row.matcher("Table: Consolidated balance sheets\nTotal assets(a) | 2025 | $4,424,900").find()).isTrue();
		assertThat(row.matcher("\nTotal assets | 2025 | $2,142,534").find()).isTrue();
		assertThat(row.matcher("\nTotal assets | 2024 | $4,002,814").find()).isFalse();
		assertThat(regex).doesNotContainIgnoringCase("december");
	}

}
