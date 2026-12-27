package com.praxis.lab.tutor.gold;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.nio.file.Path;
import java.util.List;

import org.junit.jupiter.api.Test;

class GoldSetTest {

	@Test
	void realFileLoadsWithFiftyValidQuestions() {
		List<GoldQuestion> qs = GoldSet.load(Path.of("config/gold-questions.yml"));
		assertThat(qs).hasSize(50);
		assertThat(qs).extracting(GoldQuestion::id).isEqualTo(java.util.stream.IntStream.rangeClosed(1, 50).boxed().toList());
		assertThat(qs.stream().collect(java.util.stream.Collectors.groupingBy(GoldQuestion::type,
				java.util.stream.Collectors.counting()))).containsAllEntriesOf(java.util.Map.of(GoldQuestion.Type.FIGURE, 16L,
						GoldQuestion.Type.NARRATIVE, 9L, GoldQuestion.Type.MATH, 7L, GoldQuestion.Type.ABSTAIN, 6L,
						GoldQuestion.Type.REFUSE, 7L, GoldQuestion.Type.FALSE_PREMISE, 5L));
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

}
