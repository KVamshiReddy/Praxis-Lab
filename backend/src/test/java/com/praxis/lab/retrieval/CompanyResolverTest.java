package com.praxis.lab.retrieval;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.io.StringReader;
import java.nio.file.Path;
import java.util.List;

import org.junit.jupiter.api.Test;

class CompanyResolverTest {

	/** The real config file, so a broken edit to config/companies.yml fails the build. */
	private final CompanyResolver resolver = CompanyResolver.load(Path.of("config/companies.yml"));

	private List<String> names(String question) {
		return resolver.resolve(question).companies().stream().map(CompanyResolver.Company::name).toList();
	}

	@Test
	void loadsAllConfiguredCompanies() {
		assertThat(resolver.all()).extracting(CompanyResolver.Company::name)
			.containsExactly("Apple", "Microsoft", "JPMorgan Chase", "Walmart", "Procter & Gamble");
		assertThat(resolver.find("AAPL")).get().extracting(CompanyResolver.Company::registryName).isEqualTo("Apple Inc.");
		assertThat(resolver.find("procter & gamble co.")).get().extracting(CompanyResolver.Company::name)
			.isEqualTo("Procter & Gamble");
		assertThat(resolver.find("Tesla")).isEmpty();
	}

	@Test
	void noCompanyMeansSearchEverything() {
		CompanyResolver.Resolution r = resolver.resolve("How do I read a 10-K?");
		assertThat(r.companies()).isEmpty();
		assertThat(r.searchText()).isEqualTo("How do I read a 10-K?");
	}

	@Test
	void findsNamesTickersAndAliases() {
		assertThat(names("What drove AAPL revenue?")).containsExactly("Apple");
		assertThat(names("Apple's gross margin")).containsExactly("Apple");
		assertThat(names("Chase credit card losses")).containsExactly("JPMorgan Chase");
		assertThat(names("JPMorgan Chase net interest income")).containsExactly("JPMorgan Chase");
		assertThat(names("P&G organic sales")).containsExactly("Procter & Gamble");
		assertThat(names("PG and WMT inventory")).containsExactly("Procter & Gamble", "Walmart");
	}

	@Test
	void tickersAreCaseSensitiveAndWholeWord() {
		assertThat(names("Show the pg 12 table")).isEmpty();
		assertThat(names("applesauce and pineapple sales")).isEmpty();
		assertThat(names("MSFTX fund")).isEmpty();
	}

	@Test
	void comparisonQuestionListsCompaniesInOrderAndCleansSearchText() {
		CompanyResolver.Resolution r = resolver.resolve("Compare Apple and Microsoft risk factors");
		assertThat(r.companies()).extracting(CompanyResolver.Company::name).containsExactly("Apple", "Microsoft");
		assertThat(r.searchText()).isEqualTo("and risk factors");

		assertThat(names("Microsoft versus Apple versus Walmart")).containsExactly("Microsoft", "Apple", "Walmart");
	}

	@Test
	void parsesYamlAndRejectsIncompleteEntries() {
		CompanyResolver r = CompanyResolver.parse(new StringReader("""
				companies:
				  - name: Acme
				    registry-name: Acme Corp.
				    aliases: [ACME]
				"""));
		assertThat(r.resolve("acme and ACME results").companies()).hasSize(1); // name added as an alias
		assertThatThrownBy(() -> CompanyResolver.parse(new StringReader("companies:\n  - name: X\n")))
			.hasMessageContaining("registry-name");
	}

}
