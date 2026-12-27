package com.praxis.lab.retrieval;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.nio.file.Path;
import java.util.List;

import org.junit.jupiter.api.Test;

class SynonymsTest {

	/** The real config file, so a broken edit to config/synonyms.yml fails the build. */
	private final Synonyms synonyms = Synonyms.load(Path.of("config/synonyms.yml"));

	@Test
	void mapsFinanceWording() {
		assertThat(synonyms.of("grow")).containsExactly("increase", "increased");
		assertThat(synonyms.of("Growth")).containsExactly("increase", "increased");
		assertThat(synonyms.of("drop")).containsExactly("decrease", "decreased");
		assertThat(synonyms.of("margin")).isEmpty();
	}

	@Test
	void questionTermsBecomeSynonymGroups() {
		assertThat(QueryTerms.of("How much did net sales grow this quarter?").groups(synonyms)).containsExactly(
				List.of("net sales", "total net sales"), List.of("grow", "increase", "increased"));
		assertThat(QueryTerms.of("Microsoft revenue 2026").groups(synonyms)).containsExactly(List.of("Microsoft"),
				List.of("revenue", "net sales"), List.of("2026"));
		assertThat(QueryTerms.of("profit").groups(synonyms)).containsExactly(List.of("profit", "net income", "earnings"));
		// "net" alone, or not followed by "sales", stays a single word
		assertThat(QueryTerms.of("net income 2025").groups(synonyms)).containsExactly(List.of("net"), List.of("income"),
				List.of("2025"));
		assertThat(QueryTerms.of("What is it?").groups(synonyms)).containsExactly(List.of("What is it?"));
	}

	@Test
	void tsqueryShapes() {
		List<List<String>> groups = List.of(List.of("net"), List.of("grow", "increase"));
		assertThat(PostgresFullTextRetriever.allTerms(groups, true)).isEqualTo(
				"(plainto_tsquery('english', ?)) && (plainto_tsquery('english', ?) || plainto_tsquery('english', ?))");
		assertThat(PostgresFullTextRetriever.anyTerm(groups, true)).isEqualTo(
				"(plainto_tsquery('english', ?) || plainto_tsquery('english', ?) || plainto_tsquery('english', ?))");
	}

	@Test
	void multiWordTermsAreMatchedAsPhrasesExceptTheFallbackText() {
		List<List<String>> groups = List.of(List.of("net sales", "total net sales"), List.of("2026"));
		assertThat(PostgresFullTextRetriever.allTerms(groups, true)).isEqualTo(
				"(phraseto_tsquery('english', ?) || phraseto_tsquery('english', ?)) && (plainto_tsquery('english', ?))");
		assertThat(PostgresFullTextRetriever.allTerms(List.of(List.of("What is it?")), false))
			.isEqualTo("(plainto_tsquery('english', ?))");
	}

	@Test
	void rejectsMalformedFile() {
		assertThatThrownBy(() -> Synonyms.parse("grow: increase\n")).hasMessageContaining("must map to a list");
	}

}
