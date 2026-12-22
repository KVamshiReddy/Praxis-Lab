package com.praxis.lab.sources;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.List;

import org.junit.jupiter.api.Test;

import com.praxis.lab.sources.LocalFileResolver.Match;
import com.praxis.lab.sources.LocalFileResolver.Report;
import com.praxis.lab.sources.LocalFileResolver.Resolution;

class LocalFileResolverTest {

	private static RegistryEntry entry(int no, String generated) {
		return new RegistryEntry(no, "c", "t", "guide", "p", "u", "o", "v", null, null, "l", null, generated);
	}

	private static final List<RegistryEntry> ENTRIES = List.of(
			entry(1, "01-apple-10k-fy2026.htm"),
			entry(2, "02-apple-10q-q3-fy2026.htm"),
			entry(3, "03-microsoft-10k-fy2026.htm"),
			entry(4, "04-microsoft-10q-q1-fy2027.htm"),
			entry(20, "20-price-earnings-ratio.pdf"));

	private static final List<String> FILES = List.of(
			"01-apple-10k-fy2026.htm",        // exact
			"02-apple-10q-q3fy2026.htm",      // prefix only
			"04-a.htm", "04-b.htm",           // ambiguous
			"20-pe-ratio.pdf",                // prefix only
			"99-orphan.pdf",                  // no row
			"notes.txt");                     // no prefix at all

	private final Report report = LocalFileResolver.resolve(ENTRIES, FILES);

	private Resolution row(int no) {
		return report.resolutions().stream().filter(r -> r.registryNo() == no).findFirst().orElseThrow();
	}

	@Test
	void prefersExactGeneratedName() {
		assertThat(row(1).match()).isEqualTo(Match.EXACT);
		assertThat(row(1).filename()).isEqualTo("01-apple-10k-fy2026.htm");
	}

	@Test
	void fallsBackToSingleFileWithSamePrefix() {
		assertThat(row(2).match()).isEqualTo(Match.PREFIX);
		assertThat(row(2).filename()).isEqualTo("02-apple-10q-q3fy2026.htm");
		assertThat(row(20).filename()).isEqualTo("20-pe-ratio.pdf");
	}

	@Test
	void keepsGeneratedNameWhenNoFileOrSeveralFiles() {
		assertThat(row(3).match()).isEqualTo(Match.MISSING);
		assertThat(row(3).filename()).isEqualTo("03-microsoft-10k-fy2026.htm");

		assertThat(row(4).match()).isEqualTo(Match.AMBIGUOUS);
		assertThat(row(4).filename()).isEqualTo("04-microsoft-10q-q1-fy2027.htm");
		assertThat(row(4).candidates()).containsExactly("04-a.htm", "04-b.htm");
	}

	@Test
	void reportsFilesWithNoRow() {
		assertThat(report.unmatchedFiles()).containsExactly("99-orphan.pdf", "notes.txt");
	}

	@Test
	void prefixMustBeExactlyTwoDigitsAndHyphen() {
		Report r = LocalFileResolver.resolve(List.of(entry(1, "01-x.htm")), List.of("1-x.htm", "011-x.htm", "01x.htm"));
		assertThat(r.resolutions().get(0).match()).isEqualTo(Match.MISSING);
		assertThat(r.unmatchedFiles()).hasSize(3);
	}

}
