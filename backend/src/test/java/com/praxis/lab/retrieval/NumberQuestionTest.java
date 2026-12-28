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

	private static Pattern javaPattern(String postgresRegex) {
		return Pattern.compile(postgresRegex.replace("\\m", "\\b").replace("\\M", "\\b"), Pattern.CASE_INSENSITIVE);
	}

	@Test
	void balanceSheetRowsWithParentheticalsAndJoiningWordsMatch() {
		Pattern deposits = javaPattern(PostgresFullTextRetriever.figureRowRegex(
				List.of(List.of("total"), List.of("deposits"), List.of("end"), List.of("2025"))));
		assertThat(deposits.matcher("x\nDeposits (included $20,930 and $33,768 at fair value) | 2025 | $2,559,320").find())
			.isTrue();
		assertThat(deposits.matcher("x\nDeposits with banks | 2025 | 321,596").find()).isFalse();

		Pattern cash = javaPattern(PostgresFullTextRetriever.figureRowRegex(
				List.of(List.of("cash"), List.of("cash"), List.of("equivalents"), List.of("2026"))));
		assertThat(cash.matcher("x\nCash and cash equivalents | September 26, 2026 | $36,305").find()).isTrue();

		Pattern equity = javaPattern(PostgresFullTextRetriever.figureRowRegex(List.of(List.of("total"),
				List.of("equity", "shareholders equity", "stockholders equity"), List.of("2026"))));
		assertThat(equity.matcher("x\nTotal shareholders’ equity | September 26, 2026 | 112,093").find()).isTrue();
		assertThat(equity.matcher("x\nTotal stockholders' equity | 2026 | 362,438").find()).isTrue();

		Pattern debt = javaPattern(PostgresFullTextRetriever.figureRowRegex(List.of(List.of("debt"), List.of("2026"))));
		assertThat(debt.matcher("x\nLong-term debt | 2026 | 40,152").find()).isTrue();
	}

	@Test
	void figureQueryTermsAreMeasureWordsAndYearsOnly() {
		assertThat(PostgresFullTextRetriever.figureGroups(List.of(List.of("total"), List.of("deposits"), List.of("end"),
				List.of("2025"), List.of("change", "increase")))).containsExactly(List.of("deposits"), List.of("2025"));
	}

	@ParameterizedTest
	@ValueSource(strings = { "What are Apple's total liabilities?", "How much cash does Walmart have?",
			"What is JPMorgan's long-term debt?", "What are Apple's deposits?" })
	void balanceSheetMeasuresAreNumberQuestions(String q) {
		assertThat(PostgresFullTextRetriever.isNumberQuestion(q)).as(q).isTrue();
	}

	@Test
	void segmentQuestionsNameASegmentOrSaySegment() {
		Pattern p = PostgresFullTextRetriever.segmentQuestionPattern(List.of("Americas", "Walmart U.S.", "Sam's Club"));
		assertThat(p.matcher("Apple Americas net sales 2026").find()).isTrue();
		assertThat(p.matcher("net sales of the Walmart U.S. segment").find()).isTrue();
		assertThat(p.matcher("Sam's Club operating income").find()).isTrue();
		assertThat(p.matcher("Which segment grew fastest?").find()).isTrue();
		assertThat(p.matcher("Walmart total revenues fiscal 2026").find()).isFalse();
		assertThat(p.matcher("JPMorgan total deposits 2025").find()).isFalse();
	}

	@Test
	void segmentChunkSqlEscapesRegexCharactersAndQuotes() {
		String sql = PostgresFullTextRetriever.segmentChunkSql(List.of("Walmart U.S.", "Sam's Club", "Fabric & Home Care"));
		assertThat(sql).contains("Walmart U\\.S\\.").contains("Sam.s Club").contains("Fabric & Home Care");
		assertThat(sql.chars().filter(c -> c == '\'').count() % 2).isZero();
		// Segment chunks rank last for company questions and first for segment questions.
		assertThat(PostgresFullTextRetriever.numberBoost(false, sql)).contains(sql + " THEN 0.5");
		assertThat(PostgresFullTextRetriever.numberBoost(true, sql)).contains(sql + " THEN 4.0");
	}

}
