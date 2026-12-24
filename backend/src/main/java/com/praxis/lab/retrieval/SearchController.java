package com.praxis.lab.retrieval;

import java.util.Arrays;
import java.util.List;

import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.server.ResponseStatusException;

@RestController
public class SearchController {

	private final QuestionSearch questionSearch;

	public SearchController(QuestionSearch questionSearch) {
		this.questionSearch = questionSearch;
	}

	/**
	 * For testing retrieval, e.g. GET /api/search?q=2026 Americas net sales&company=Apple&form=10-K.
	 * company may repeat or be comma-separated; without it, companies named in q are used. limit is capped at 8.
	 */
	@GetMapping("/api/search")
	public QuestionSearch.Result search(@RequestParam("q") String q,
			@RequestParam(name = "company", required = false) List<String> company,
			@RequestParam(name = "form", required = false) String form,
			@RequestParam(name = "limit", defaultValue = "8") int limit) {
		List<String> companies = company == null ? List.of()
				: company.stream().flatMap(c -> Arrays.stream(c.split(","))).map(String::strip)
					.filter(c -> !c.isEmpty()).toList();
		try {
			return questionSearch.search(q, companies, form, limit);
		}
		catch (IllegalArgumentException e) {
			throw new ResponseStatusException(HttpStatus.BAD_REQUEST, e.getMessage(), e);
		}
	}

}
