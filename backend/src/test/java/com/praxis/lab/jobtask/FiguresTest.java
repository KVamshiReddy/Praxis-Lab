package com.praxis.lab.jobtask;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.Test;

class FiguresTest {

	@Test
	void millionsIgnoreCommasAndDollarAndAcceptBillionsAtThePrecisionShown() {
		assertThat(Figures.matches("$331,839 million", "331,839", "million")).isTrue();
		assertThat(Figures.matches("331839", "331,839", "million")).isTrue();
		assertThat(Figures.matches("about $331.8 billion", "331,839", "million")).isTrue();
		assertThat(Figures.matches("$332 billion", "331,839", "million")).isTrue();
		assertThat(Figures.matches("$331.9 billion", "331,839", "million")).isFalse();
		// One significant digit is too coarse to count as the figure.
		assertThat(Figures.matches("$0.3 trillion", "331,839", "million")).isFalse();
		assertThat(Figures.matches("$281,724 million", "331,839", "million")).isFalse();
		assertThat(Figures.matches("3,318,390", "331,839", "million")).isFalse();
	}

	@Test
	void dollarsAreExactAndPercentsCompareAtTheCoarserPrecision() {
		assertThat(Figures.matches("$17.95 per diluted share", "17.95", "usd")).isTrue();
		assertThat(Figures.matches("$18.00", "17.95", "usd")).isFalse();
		for (String ok : new String[] { "33%", "33.0%", "33.01%", "33.0102%" }) {
			assertThat(Figures.matches(ok, "33.01", "percent")).as(ok).isTrue();
		}
		assertThat(Figures.matches("33.1%", "33.01", "percent")).isFalse();
		assertThat(Figures.matches("47%", "46.78", "percent")).isTrue();
		assertThat(Figures.matches("46.7%", "46.78", "percent")).isFalse();
	}

	@Test
	void yearsAreNotFigures() {
		assertThat(Figures.figures("fiscal 2026")).isEmpty();
		// A day or a small count is not looked up in a passage.
		assertThat(Figures.significant("fiscal year ended June 30, 2026: $17.95 and 3 risks"))
			.extracting(Object::toString).containsExactly("17.95");
		assertThat(Figures.figures("$1,234.5 in 2026")).extracting(Object::toString).containsExactly("1234.5");
		assertThat(Figures.matches("fiscal 2026", "2,026", "million")).isFalse();
	}

	@Test
	void aValueAppearsInAPassageExactlyOrInBillions() {
		String passage = "Total revenue | 2026 | 331,839\nTotal revenue | 2025 | 281,724";
		assertThat(Figures.appearsIn("$331,839 million", passage)).isTrue();
		assertThat(Figures.appearsIn("$281.7 billion", passage)).isTrue();
		assertThat(Figures.appearsIn("$133,749 million", passage)).isFalse();
		// The year in the value does not make it "appear".
		assertThat(Figures.appearsIn("$133,749 million in 2026", passage)).isFalse();
		assertThat(Figures.appearsIn("June 30", "Due in 30 days")).isFalse();
	}

}
