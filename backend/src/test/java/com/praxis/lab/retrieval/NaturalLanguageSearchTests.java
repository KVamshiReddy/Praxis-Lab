package com.praxis.lab.retrieval;

import static org.assertj.core.api.Assertions.assertThat;
import static org.junit.jupiter.api.Assumptions.assumeTrue;

import java.util.List;
import java.util.stream.Stream;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;

/**
 * Natural-language questions against the ingested data in the local database (run ingestion first; skipped if
 * there are no chunks). Each question must return a chunk of the named company from an expected section.
 */
@SpringBootTest
class NaturalLanguageSearchTests {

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
				Arguments.of("What are Apple's main risk factors?", "Apple", List.of("Risk Factors")),
				Arguments.of("How much did Walmart's net sales grow this quarter?", "Walmart", List.of("MD&A")),
				Arguments.of("What does Microsoft say about competition?", "Microsoft",
						List.of("Item 1 Business", "Risk Factors")),
				Arguments.of("How does P&G manage foreign currency risk?", "Procter & Gamble",
						List.of("Market Risk", "MD&A", "Risk Management")),
				Arguments.of("What are JPMorgan's biggest credit risks?", "JPMorgan Chase",
						List.of("Risk Factors", "MD&A")));
	}

	@ParameterizedTest(name = "{0}")
	@MethodSource("questions")
	void questionFindsTheRightSectionInTop3(String question, String company, List<String> expectedSections) {
		QuestionSearch.Result result = questionSearch.search(question, List.of(), null, 8);
		List<RetrievedChunk> top3 = result.groups().stream().flatMap(g -> g.results().stream()).limit(3).toList();
		boolean ok = top3.stream().anyMatch(h -> expectedSections.stream().anyMatch(h.contextHeader()::contains));

		StringBuilder report = new StringBuilder(String.format("%nQ: %s%n   terms=\"%s\"  expected one of %s  -> %s%n",
				question, QueryTerms.of(result.searchText()).text(), expectedSections, ok ? "PASS" : "FAIL"));
		for (int i = 0; i < top3.size(); i++) {
			RetrievedChunk r = top3.get(i);
			report.append(String.format("   %d. %.3f [%s] %s%n        %s%n", i + 1, r.score(), r.match(),
					r.contextHeader(), r.text().substring(0, Math.min(140, r.text().length())).replace('\n', ' ')));
		}
		System.out.print(report);

		assertThat(result.companies()).containsExactly(company);
		assertThat(ok).as("no top-3 result from %s:%s", expectedSections, report).isTrue();
	}

}
