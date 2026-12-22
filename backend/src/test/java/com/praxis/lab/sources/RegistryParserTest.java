package com.praxis.lab.sources;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.time.LocalDate;
import java.util.List;

import org.junit.jupiter.api.Test;

class RegistryParserTest {

	private static final String SAMPLE = """
			# Sample registry

			Some intro text | with a pipe that is not a table.

			| # | Company or publisher | Document | Type | Period or date | URL | Owner | Version | Date added | Expiry date | License | Notes |
			|---|---|---|---|---|---|---|---|---|---|---|---|
			|1|Apple Inc.|Annual Report|10-K|FY ended 2026-09-26|https://example.com/aapl|Apple Inc.|FY2026 10-K|2026-12-20|2027-11-03|Public, SEC EDGAR|Primary doc aapl.htm|
			|4|Procter & Gamble Co.|Quarterly Report|10-Q|Q1 FY2027|https://example.com/pg|Procter & Gamble Co.|Q1 FY2027 10-Q|2026-12-20|2027-10-22|Public, SEC EDGAR||
			|11|Investor.gov|How to Read a 10-K|guide|Accessed 2026-12-20|https://example.com/guide|SEC|Web guide|2026-12-20|2027-12-20|Public, Investor.gov|Filing sections|
			|20|Investor.gov|Price-earnings (P/E) Ratio (Glossary)|guide|Accessed|https://example.com/pe|SEC|Web guide|2026-12-20||Public|x|

			Trailing paragraph after the table.
			""";

	@Test
	void parsesRowsKeepingOriginalNumbersWithGaps() {
		List<RegistryEntry> entries = RegistryParser.parse(SAMPLE);

		assertThat(entries).extracting(RegistryEntry::registryNo).containsExactly(1, 4, 11, 20);

		RegistryEntry apple = entries.get(0);
		assertThat(apple.companyOrPublisher()).isEqualTo("Apple Inc.");
		assertThat(apple.title()).isEqualTo("Annual Report");
		assertThat(apple.docType()).isEqualTo("10-K");
		assertThat(apple.period()).isEqualTo("FY ended 2026-09-26");
		assertThat(apple.url()).isEqualTo("https://example.com/aapl");
		assertThat(apple.owner()).isEqualTo("Apple Inc.");
		assertThat(apple.version()).isEqualTo("FY2026 10-K");
		assertThat(apple.dateAdded()).isEqualTo(LocalDate.of(2026, 12, 20));
		assertThat(apple.expiryDate()).isEqualTo(LocalDate.of(2027, 11, 3));
		assertThat(apple.license()).isEqualTo("Public, SEC EDGAR");
		assertThat(apple.notes()).isEqualTo("Primary doc aapl.htm");
	}

	@Test
	void blankCellsBecomeNull() {
		List<RegistryEntry> entries = RegistryParser.parse(SAMPLE);
		assertThat(entries.get(1).notes()).isNull();
		assertThat(entries.get(3).expiryDate()).isNull();
	}

	@Test
	void buildsLocalFilenames() {
		assertThat(RegistryParser.parse(SAMPLE)).extracting(RegistryEntry::localFilename).containsExactly(
				"01-apple-10k-fy2026.htm",
				"04-procter-gamble-10q-q1-fy2027.htm",
				"11-how-to-read-a-10k.pdf",
				"20-price-earnings-ratio.pdf");
	}

	@Test
	void rejectsMissingTableAndDuplicateNumbers() {
		assertThatThrownBy(() -> RegistryParser.parse("# nothing here"))
				.isInstanceOf(IllegalArgumentException.class)
				.hasMessageContaining("Registry table not found");

		String dup = SAMPLE.replace("|4|Procter", "|1|Procter");
		assertThatThrownBy(() -> RegistryParser.parse(dup))
				.isInstanceOf(IllegalArgumentException.class)
				.hasMessageContaining("duplicate registry number 1");
	}

}
