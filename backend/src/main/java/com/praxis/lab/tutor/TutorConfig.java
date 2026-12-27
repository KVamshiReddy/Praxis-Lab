package com.praxis.lab.tutor;

import java.math.BigDecimal;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

import com.praxis.lab.retrieval.QuestionSearch;

@Configuration
public class TutorConfig {

	@Bean(destroyMethod = "close")
	BedrockModelClient modelClient(@Value("${praxis.tutor.region}") String region,
			@Value("${praxis.tutor.model-id}") String modelId, @Value("${praxis.tutor.aws-profile}") String profile) {
		return new BedrockModelClient(region, modelId, profile);
	}

	@Bean
	ModelPricing modelPricing(@Value("${praxis.tutor.pricing.input-usd-per-million-tokens}") BigDecimal input,
			@Value("${praxis.tutor.pricing.output-usd-per-million-tokens}") BigDecimal output) {
		return new ModelPricing(input, output);
	}

	@Bean
	TutorService tutorService(QuestionSearch search, ModelClient model, UsageLedger ledger, ModelPricing pricing,
			@Value("${praxis.tutor.max-tokens}") int maxTokens, @Value("${praxis.tutor.max-passages}") int maxPassages) {
		return new TutorService(search, model, ledger, pricing, maxTokens, maxPassages);
	}

}
