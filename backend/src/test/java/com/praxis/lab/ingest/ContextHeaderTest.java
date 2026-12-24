package com.praxis.lab.ingest;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.Test;

class ContextHeaderTest {

	@Test
	void buildsHeaderFromRegistryAndChunk() {
		assertThat(ContextHeader.build("Apple Inc.", "10-K", "FY ended 2026-09-26, filed 2026-11-03",
				"Item 8 Financial Statements",
				"The following tables show information by reportable segment for 2026, 2025 and 2024 (in millions):"))
			.isEqualTo("Apple Inc. | 10-K | FY ended 2026-09-26 | Item 8 Financial Statements | in millions");
	}

	@Test
	void omitsMissingParts() {
		assertThat(ContextHeader.build("Apple Inc.", "10-K", "FY ended 2026-09-26", "Item 1A Risk Factors", null))
			.isEqualTo("Apple Inc. | 10-K | FY ended 2026-09-26 | Item 1A Risk Factors");
		assertThat(ContextHeader.build("Investor.gov", "guide", "Accessed 2026-12-20", "Stocks - FAQs", ""))
			.isEqualTo("Investor.gov | guide | Accessed 2026-12-20 | Stocks - FAQs");
	}

	@Test
	void normalizesUnits() {
		assertThat(ContextHeader.units("(Amounts in Billions, except per share amounts)")).isEqualTo("in billions");
		assertThat(ContextHeader.units("($ in thousands)")).isEqualTo("in thousands");
		assertThat(ContextHeader.units("Percent change")).isNull();
	}


	@Test
	void includesNoteBetweenSectionAndUnits() {
		assertThat(ContextHeader.build("Apple Inc.", "10-K", "FY ended 2026-09-26, filed 2026-11-03",
				"Item 8 Financial Statements", "Note 14 Segment Information and Geographic Data", "(in millions)"))
			.isEqualTo("Apple Inc. | 10-K | FY ended 2026-09-26 | Item 8 Financial Statements"
					+ " | Note 14 Segment Information and Geographic Data | in millions");
	}

}
