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
				List.of("net"), List.of("sales"), List.of("grow", "increase", "increased"), List.of("quarter"));
		assertThat(QueryTerms.of("What is it?").groups(synonyms)).containsExactly(List.of("What is it?"));
	}

	@Test
	void tsqueryShapes() {
		List<List<String>> groups = List.of(List.of("net"), List.of("grow", "increase"));
		assertThat(PostgresFullTextRetriever.allTerms(groups)).isEqualTo(
				"(plainto_tsquery('english', ?)) && (plainto_tsquery('english', ?) || plainto_tsquery('english', ?))");
		assertThat(PostgresFullTextRetriever.anyTerm(groups)).isEqualTo(
				"(plainto_tsquery('english', ?) || plainto_tsquery('english', ?) || plainto_tsquery('english', ?))");
	}

	@Test
	void rejectsMalformedFile() {
		assertThatThrownBy(() -> Synonyms.parse("grow: increase\n")).hasMessageContaining("must map to a list");
	}

}
