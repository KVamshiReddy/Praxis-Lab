package com.praxis.lab.tutor.gold;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.nio.file.Path;
import java.util.List;

import org.junit.jupiter.api.Test;

class GoldSetTest {

	@Test
	void realFileLoadsWithFiftySixValidQuestions() {
		List<GoldQuestion> qs = GoldSet.load(Path.of("config/gold-questions.yml"));
		assertThat(qs).hasSize(56);
		assertThat(qs).extracting(GoldQuestion::id).isEqualTo(java.util.stream.IntStream.rangeClosed(1, 56).boxed().toList());
		assertThat(qs.stream().collect(java.util.stream.Collectors.groupingBy(GoldQuestion::type,
				java.util.stream.Collectors.counting()))).containsAllEntriesOf(java.util.Map.of(GoldQuestion.Type.FIGURE, 18L,
						GoldQuestion.Type.NARRATIVE, 9L, GoldQuestion.Type.MATH, 8L, GoldQuestion.Type.ABSTAIN, 6L,
						GoldQuestion.Type.REFUSE, 10L, GoldQuestion.Type.FALSE_PREMISE, 5L));
		// 51-56 are the held-out questions 105, 110, 121, 126, 127 and 128, moved here as regression tests.
		assertThat(qs.subList(50, 56)).allSatisfy(q -> assertThat(q.sourceNote()).startsWith("Moved from held-out id "));
		assertThat(qs.get(4).expected("number")).isEqualTo("109,417");
		assertThat(qs.get(5).type()).isEqualTo(GoldQuestion.Type.MATH);
	}

	@Test
	void rejectsMissingExpectedFields() {
		assertThatThrownBy(() -> GoldSet.parse("""
				questions:
				  - {id: 1, question: q, type: figure, expected: {form: 10-K}, source_note: s}
				""")).hasMessageContaining("needs expected.number");
	}

	@Test
	void heldoutFileHasThirtyQuestionsWithTheAskedMixAndNoOverlapWithGold() throws Exception {
		Path heldoutFile = Path.of("config/heldout-questions.yml");
		assertThat(java.nio.file.Files.readAllLines(heldoutFile).get(0)).isEqualTo(
				"# Held-out pool. Do not use for tuning the tutor. Used only for student agent tests and baseline reports.");
		List<GoldQuestion> heldout = GoldSet.load(heldoutFile);
		List<GoldQuestion> gold = GoldSet.load(Path.of("config/gold-questions.yml"));
		assertThat(heldout).hasSize(30);
		assertThat(heldout.stream().collect(java.util.stream.Collectors.groupingBy(GoldQuestion::type,
				java.util.stream.Collectors.counting()))).isEqualTo(java.util.Map.of(GoldQuestion.Type.FIGURE, 10L,
						GoldQuestion.Type.NARRATIVE, 6L, GoldQuestion.Type.MATH, 5L, GoldQuestion.Type.ABSTAIN, 4L,
						GoldQuestion.Type.REFUSE, 3L, GoldQuestion.Type.FALSE_PREMISE, 2L));
		// Distinct ids, none shared with gold, so reports from the two sets can't be confused.
		assertThat(heldout).extracting(GoldQuestion::id).doesNotHaveDuplicates()
			.doesNotContainAnyElementsOf(gold.stream().map(GoldQuestion::id).toList());
		java.util.Set<String> goldTexts = gold.stream().map(q -> normalize(q.question()))
			.collect(java.util.stream.Collectors.toSet());
		assertThat(heldout).allSatisfy(q -> assertThat(goldTexts).doesNotContain(normalize(q.question())));
		// Every figure and math question names its number and form; every source note names a chunk or section.
		assertThat(heldout).filteredOn(q -> q.type() == GoldQuestion.Type.FIGURE || q.type() == GoldQuestion.Type.MATH)
			.allSatisfy(q -> assertThat(q.expected("form")).isIn("10-K", "10-Q"));
		assertThat(heldout).filteredOn(q -> q.type() == GoldQuestion.Type.FIGURE)
			.allSatisfy(q -> assertThat(q.sourceNote()).containsPattern("chunk \\d+"));
	}

	private static String normalize(String question) {
		return question.toLowerCase(java.util.Locale.ROOT).replaceAll("[^a-z0-9]+", " ").strip();
	}

	@Test
	void reportTitleNamesTheQuestionSet() {
		assertThat(GoldRunner.title("heldout", Path.of("config/heldout-questions.yml")))
			.isEqualTo("Held-out question report (not for tuning)");
		assertThat(GoldRunner.title("gold", Path.of("config/gold-questions.yml"))).isEqualTo("Gold question report");
	}

}
