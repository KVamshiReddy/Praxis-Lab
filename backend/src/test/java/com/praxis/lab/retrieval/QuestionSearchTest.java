package com.praxis.lab.retrieval;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;

import org.junit.jupiter.api.Test;

class QuestionSearchTest {

	private record Call(String query, int limit, SearchFilter filter) {
	}

	/** Records calls and returns one fake chunk per allowed result. */
	private static final class FakeRetriever implements Retriever {

		final List<Call> calls = new ArrayList<>();

		@Override
		public List<RetrievedChunk> search(String query, int limit, SearchFilter filter) {
			calls.add(new Call(query, limit, filter));
			List<RetrievedChunk> out = new ArrayList<>();
			String company = filter.companies().isEmpty() ? null : filter.companies().get(0);
			for (int i = 0; i < limit; i++) {
				out.add(new RetrievedChunk(i, 1, 1, company, "t", "s", "h", null, i, 1.0, "x", "all"));
			}
			return out;
		}

	}

	private final FakeRetriever retriever = new FakeRetriever();
	private final QuestionSearch search = new QuestionSearch(retriever,
			CompanyResolver.load(Path.of("config/companies.yml")));

	@Test
	void noCompanySearchesEverythingOnce() {
		QuestionSearch.Result r = search.search("how do I read a 10-K", List.of(), null, 8);
		assertThat(retriever.calls).containsExactly(new Call("how do I read a 10-K", 8, SearchFilter.NONE));
		assertThat(r.groups()).singleElement().satisfies(g -> assertThat(g.company()).isNull());
	}

	@Test
	void explicitCompanyAndFormFilter() {
		search.search("2026 Americas net sales", List.of("Apple"), "10-k", 3);
		assertThat(retriever.calls).containsExactly(
				new Call("2026 Americas net sales", 3, new SearchFilter(List.of("Apple Inc."), "10-K")));
	}

	@Test
	void twoCompaniesAreSearchedSeparatelyWithShareOfLimit() {
		QuestionSearch.Result r = search.search("Compare Apple and Microsoft risk factors", List.of(), null, 8);

		assertThat(r.companies()).containsExactly("Apple", "Microsoft");
		assertThat(r.searchText()).isEqualTo("and risk factors");
		assertThat(retriever.calls).containsExactly(
				new Call("and risk factors", 4, new SearchFilter(List.of("Apple Inc."), null)),
				new Call("and risk factors", 4, new SearchFilter(List.of("Microsoft Corporation"), null)));
		assertThat(r.groups()).extracting(QuestionSearch.Group::company).containsExactly("Apple", "Microsoft");
		assertThat(r.groups()).allSatisfy(g -> assertThat(g.results()).hasSize(4));
	}

	@Test
	void manyCompaniesGetAtLeastOneResultEach() {
		search.search("Apple Microsoft JPM Walmart P&G margins", List.of(), null, 8);
		assertThat(retriever.calls).hasSize(5).allSatisfy(c -> assertThat(c.limit()).isEqualTo(1));
	}

	@Test
	void rejectsUnknownCompanyAndBadForm() {
		assertThatThrownBy(() -> search.search("x", List.of("Tesla"), null, 8)).hasMessageContaining("unknown company");
		assertThatThrownBy(() -> search.search("x", List.of(), "8-K", 8)).hasMessageContaining("10-K or 10-Q");
	}

	@Test
	void aQuestionAcrossAllCompaniesIsSearchedOncePerCompany() {
		QuestionSearch.Result r = search.search(
				"Which of the five companies had the highest total revenue in its latest fiscal year?", List.of(), null, 6);

		assertThat(r.companies()).containsExactly("Apple", "Microsoft", "JPMorgan Chase", "Walmart", "Procter & Gamble");
		assertThat(retriever.calls).hasSize(5).allSatisfy(c -> assertThat(c.limit()).isEqualTo(1));
		assertThat(QuestionSearch.ALL_COMPANIES.matcher("How does each company describe competition?").find()).isTrue();
		assertThat(QuestionSearch.ALL_COMPANIES.matcher("What does the Company say about competition?").find()).isFalse();
	}

}
