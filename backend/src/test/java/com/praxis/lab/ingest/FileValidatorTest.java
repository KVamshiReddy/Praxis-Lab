package com.praxis.lab.ingest;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.Test;

class FileValidatorTest {

	private static final String TEXT = "Revenue increased because of strong demand. ".repeat(60);

	@Test
	void acceptsRealFilingAndGuide() {
		assertThat(FileValidator.validate("04-msft-10q.htm", "10-Q", 5_000_000, "<html>...</html>", TEXT)).isEmpty();
		assertThat(FileValidator.validate("18-eps.pdf", "guide", 60_000, null, TEXT)).isEmpty();
	}

	@Test
	void rejectsSmallFilingOnlyForFilings() {
		assertThat(FileValidator.validate("01-apple-10k.htm", "10-K", 6_475, "", TEXT))
			.singleElement().asString().contains("under 100 KB");
		assertThat(FileValidator.validate("18-eps.pdf", "guide", 6_475, null, TEXT)).isEmpty();
	}

	@Test
	void rejectsViewerStub() {
		assertThat(FileValidator.validate("02-a.htm", "10-Q", 200_000, "<title>XBRL Viewer</title>", TEXT))
			.anySatisfy(r -> assertThat(r).contains("XBRL Viewer"));
	}

	@Test
	void rejectsAlmostNoText() {
		assertThat(FileValidator.validate("13-x.pdf", "guide", 800_000, null, "Page 1 2 3 ©"))
			.singleElement().asString().contains("words of text extracted");
	}

}
