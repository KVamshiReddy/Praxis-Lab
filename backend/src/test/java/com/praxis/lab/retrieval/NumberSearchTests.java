package com.praxis.lab.retrieval;

import static org.assertj.core.api.Assertions.assertThat;
import static org.junit.jupiter.api.Assumptions.assumeTrue;

import java.util.List;
import java.util.regex.Pattern;
import java.util.stream.Stream;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;

/**
 * Number questions against the ingested data (skipped if there are no chunks): a top-3 chunk must hold the
 * company's headline total for that year, in a row of the asked measure, e.g.
 * "Total net sales | Years Ended September 26, 2026 | 478,834" or "Revenue | 2026 | $331,839". The amounts are the
 * totals in each 10-K's income statement.
 */
@SpringBootTest
class NumberSearchTests {

	@Autowired
	QuestionSearch questionSearch;

	@Autowired
	JdbcTemplate jdbc;

	@BeforeEach
	void requireIngestedData() {
		Integer chunks = jdbc.queryForObject("SELECT count(*) FROM chunks", Integer.class);
		assumeTrue(chunks != null && chunks > 0, "no ingested chunks; run with --praxis.ingest=true first");
	}

	static Stream<Arguments> questions() {
		return Stream.of(
				Arguments.of("Apple net sales 2026", "Apple", "net sales", "478,834"),
				Arguments.of("Apple net sales fiscal 2026", "Apple", "net sales", "478,834"),
				Arguments.of("Microsoft revenue 2026", "Microsoft", "revenue", "331,839"),
				Arguments.of("JPMorgan net income 2025", "JPMorgan Chase", "net income", "57,048"),
				Arguments.of("Walmart total revenues fiscal 2026", "Walmart", "revenues", "713,163"),
				Arguments.of("P&G net sales 2026", "Procter & Gamble", "net sales", "87,032"),
				Arguments.of("How much did Apple's net sales grow from 2025 to 2026?", "Apple", "net sales", "416,161"));
	}

	/** A row "[Total] <measure> | <column> | [$]<amount>"; the amount must be followed by a non-digit or the end. */
	static Pattern figureRow(String measure, String amount) {
		return Pattern.compile("(?im)^\\s*(total\\s+)?" + Pattern.quote(measure) + "\\s*\\|[^|\\n]{0,80}\\|\\s*\\$?\\s?"
				+ Pattern.quote(amount) + "(?![0-9])");
	}

	@ParameterizedTest(name = "{0}")
	@MethodSource("questions")
	void headlineFigureIsInTop3(String question, String company, String measure, String amount) {
		QuestionSearch.Result result = questionSearch.search(question, List.of(), null, 6);
		List<RetrievedChunk> top3 = result.groups().stream().flatMap(g -> g.results().stream()).limit(3).toList();
		Pattern row = figureRow(measure, amount);
		boolean ok = top3.stream().anyMatch(c -> row.matcher(c.text()).find());

		StringBuilder report = new StringBuilder(String.format("%nQ: %s  (looking for \"[Total] %s | ... | %s\") -> %s%n",
				question, measure, amount, ok ? "PASS" : "FAIL"));
		for (int i = 0; i < top3.size(); i++) {
			RetrievedChunk c = top3.get(i);
			report.append(String.format("   %d. %.4f [%s]%s %s%n", i + 1, c.score(), c.match(),
					row.matcher(c.text()).find() ? " *figure*" : "", c.contextHeader()));
		}
		System.out.print(report);

		assertThat(result.companies()).containsExactly(company);
		assertThat(ok).as("no top-3 chunk with a '%s ... %s' row:%s", measure, amount, report).isTrue();
	}

	/** Each company in a comparison gets its own figure-first search, so both income statements are in the passages. */
	@org.junit.jupiter.api.Test
	void comparisonGetsEachCompanysIncomeStatement() {
		QuestionSearch.Result result = questionSearch.search(
				"Compare Apple's and Microsoft's net income for fiscal 2026. Which was higher, and by how much?", List.of(),
				null, 6);
		assertThat(result.companies()).containsExactly("Apple", "Microsoft");
		assertThat(result.groups()).hasSize(2);
		assertThat(result.groups().get(0).results()).anyMatch(c -> figureRow("net income", "132,175").matcher(c.text()).find());
		assertThat(result.groups().get(1).results()).anyMatch(c -> figureRow("net income", "133,749").matcher(c.text()).find());
	}

	/** Annual questions rank 10-K chunks above 10-Q chunks. */
	@org.junit.jupiter.api.Test
	void annualQuestionsRank10KAbove10Q() {
		List<RetrievedChunk> top = questionSearch.search("What are Apple's main risk factors?", List.of(), null, 6).groups()
			.get(0).results();
		assertThat(top.get(0).contextHeader()).contains("| 10-K |");
		int first10Q = java.util.stream.IntStream.range(0, top.size()).filter(i -> top.get(i).contextHeader().contains("| 10-Q |"))
			.findFirst().orElse(top.size());
		assertThat(top.subList(first10Q, top.size())).allMatch(c -> !c.contextHeader().contains("| 10-K |"));
	}

	/**
	 * Gold Q18: the firm's total assets are on the balance sheet ("Total assets(a) | 2025 | $4,424,900"); the
	 * Commercial & Investment Bank segment table in MD&A has "Total assets | 2025 | $2,142,534". A firm-wide balance
	 * sheet (Item 8, or the MD&A balance sheet analysis, which repeats it) must come first, and the segment table after.
	 */
	@org.junit.jupiter.api.Test
	void totalAssetsAtADateComeFromTheBalanceSheetFirst() {
		List<RetrievedChunk> results = questionSearch
			.search("What were JPMorgan's total assets at December 31, 2025?", List.of(), null, 6)
			.groups()
			.get(0)
			.results();
		RetrievedChunk first = results.get(0);
		assertThat(first.match()).isEqualTo("figure");
		assertThat(first.contextHeader()).contains("| 10-K |");
		assertThat(first.text()).containsPattern("Total assets(\\(a\\))? \\| 2025 \\| \\$4,424,900");
		int segment = java.util.stream.IntStream.range(0, results.size())
			.filter(i -> results.get(i).text().contains("$2,142,534"))
			.findFirst()
			.orElse(results.size());
		assertThat(segment).isGreaterThan(0);
	}

	private List<RetrievedChunk> top(String question) {
		return questionSearch.search(question, List.of(), null, 6).groups().get(0).results();
	}

	/** Gold Q51: the balance sheet's deposits, not a segment's (Asset & Wealth Management, $257,316). */
	@org.junit.jupiter.api.Test
	void companyDepositsComeFromTheBalanceSheetNotASegmentTable() {
		List<RetrievedChunk> results = top("What were JPMorgan's total deposits at the end of 2025?");
		assertThat(results.get(0).match()).isEqualTo("figure");
		assertThat(results.get(0).text()).contains("| 2025 | $2,559,320");
		int segment = java.util.stream.IntStream.range(0, results.size())
			.filter(i -> results.get(i).text().contains("257,316")).findFirst().orElse(results.size());
		assertThat(segment).isGreaterThan(1);
	}

	/** A balance sheet measure with no segment named: the consolidated balance sheet first. */
	@org.junit.jupiter.api.Test
	void companyTotalAssetsComeFromTheBalanceSheet() {
		RetrievedChunk first = top("What were Apple's total assets at September 26, 2026?").get(0);
		assertThat(first.text()).contains("Total assets | September 26, 2026 | $404,548");
		assertThat(first.contextHeader()).contains("Item 8 Financial Statements");
	}

	/** A question that names a segment gets the segment table first. */
	@org.junit.jupiter.api.Test
	void segmentQuestionGetsTheSegmentTableFirst() {
		RetrievedChunk first = top("What were net sales of Apple's Europe segment in fiscal 2026?").get(0);
		assertThat(first.contextHeader() + "\n" + first.text()).containsIgnoringCase("segment");
		assertThat(first.text()).contains("Europe");
	}

}
