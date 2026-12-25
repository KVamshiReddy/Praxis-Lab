package com.praxis.lab.retrieval;

import java.nio.file.Path;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

@Configuration
public class RetrievalConfig {

	@Bean
	CompanyResolver companyResolver(@Value("${praxis.companies.file}") String file) {
		return CompanyResolver.load(Path.of(file));
	}

	@Bean
	Synonyms synonyms(@Value("${praxis.search.synonyms-file}") String file) {
		return Synonyms.load(Path.of(file));
	}

	@Bean
	QuestionSearch questionSearch(Retriever retriever, CompanyResolver resolver) {
		return new QuestionSearch(retriever, resolver);
	}

}
