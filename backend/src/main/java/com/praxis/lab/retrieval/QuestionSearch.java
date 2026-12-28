package com.praxis.lab.retrieval;

import java.util.ArrayList;
import java.util.List;

/**
 * Turns a question into one or more filtered retrievals. Companies come from the explicit list if given, otherwise
 * from the question. None: one search over everything. One: one filtered search. Two or more: one search per
 * company with a share of the limit each, so comparison questions get both sides.
 */
public class QuestionSearch {

	public record Group(String company, List<RetrievedChunk> results) {
	}

	public record Result(String question, String searchText, List<String> companies, String form, List<Group> groups) {
	}

	private final Retriever retriever;
	private final CompanyResolver resolver;

	/**
	 * A question across all companies without naming them ("Which of the five companies had the highest ..."):
	 * searched once per company, like a question that names several, so every company's figure is in the passages.
	 */
	static final java.util.regex.Pattern ALL_COMPANIES = java.util.regex.Pattern.compile(
			"(?i)\\b(which|what)\\s+(one\\s+)?(of\\s+(the|these|those)\\s+)?(\\w+\\s+)?compan(y|ies)\\b"
					+ "|\\b(all|each|every)\\s+(of\\s+the\\s+)?(\\w+\\s+)?compan(y|ies)\\b"
					+ "|\\bacross\\s+(the\\s+)?(\\w+\\s+)?companies\\b");

	public QuestionSearch(Retriever retriever, CompanyResolver resolver) {
		this.retriever = retriever;
		this.resolver = resolver;
	}

	/** Names (config/companies.yml "name") of the companies the question names, in order. */
	public List<String> companiesNamed(String question) {
		return resolver.resolve(question).companies().stream().map(CompanyResolver.Company::name).toList();
	}

	/**
	 * Like {@link #search} for a student agent limited to some companies. The question's own companies are used when
	 * it names any (the caller has already checked they are in scope). A question across "all companies" is searched
	 * once per company in scope. A question that names none is searched once, filtered to the companies in scope, or
	 * without a company filter when every company is in scope (as the tutor does).
	 */
	public Result searchWithin(String question, List<String> scope, String form, int limit) {
		CompanyResolver.Resolution resolution = resolver.resolve(question);
		boolean allInScope = resolver.all().stream().allMatch(c -> scope.contains(c.name()));
		if (!resolution.companies().isEmpty() || allInScope) {
			return search(question, List.of(), form, limit);
		}
		if (ALL_COMPANIES.matcher(question).find()) {
			return search(question, scope, form, limit);
		}
		List<String> registryNames = scope.stream()
			.map(n -> resolver.find(n).orElseThrow(() -> new IllegalArgumentException("unknown company '" + n + "'")))
			.map(CompanyResolver.Company::registryName)
			.toList();
		int capped = Math.max(1, Math.min(limit, Retriever.MAX_LIMIT));
		SearchFilter filter = new SearchFilter(registryNames, form);
		return new Result(question, resolution.searchText(), List.copyOf(scope), filter.form(),
				List.of(new Group(null, retriever.search(resolution.searchText(), capped, filter))));
	}

	/** @throws IllegalArgumentException for an unknown company or a form other than 10-K / 10-Q */
	public Result search(String question, List<String> explicitCompanies, String form, int limit) {
		CompanyResolver.Resolution resolution = resolver.resolve(question);
		List<CompanyResolver.Company> companies = new ArrayList<>();
		if (explicitCompanies != null && !explicitCompanies.isEmpty()) {
			for (String name : explicitCompanies) {
				CompanyResolver.Company c = resolver.find(name)
					.orElseThrow(() -> new IllegalArgumentException("unknown company '" + name + "'; known: "
							+ resolver.all().stream().map(CompanyResolver.Company::name).toList()));
				if (!companies.contains(c)) {
					companies.add(c);
				}
			}
		}
		else {
			companies.addAll(resolution.companies());
		}
		if (companies.isEmpty() && ALL_COMPANIES.matcher(question).find()) {
			companies.addAll(resolver.all());
		}
		String text = resolution.searchText();
		int capped = Math.max(1, Math.min(limit, Retriever.MAX_LIMIT));
		String normalizedForm = new SearchFilter(List.of(), form).form();

		List<Group> groups = new ArrayList<>();
		if (companies.size() <= 1) {
			List<String> names = companies.stream().map(CompanyResolver.Company::registryName).toList();
			String label = companies.isEmpty() ? null : companies.get(0).name();
			groups.add(new Group(label, retriever.search(text, capped, new SearchFilter(names, normalizedForm))));
		}
		else {
			int perCompany = Math.max(1, capped / companies.size());
			for (CompanyResolver.Company c : companies) {
				groups.add(new Group(c.name(),
						retriever.search(text, perCompany, new SearchFilter(List.of(c.registryName()), normalizedForm))));
			}
		}
		return new Result(question, text, companies.stream().map(CompanyResolver.Company::name).toList(),
				normalizedForm, groups);
	}

}
