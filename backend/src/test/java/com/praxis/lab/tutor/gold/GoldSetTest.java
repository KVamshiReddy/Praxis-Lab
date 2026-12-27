package com.praxis.lab.tutor.gold;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.nio.file.Path;
import java.util.List;

import org.junit.jupiter.api.Test;

class GoldSetTest {

	@Test
	void realFileLoadsWithTenValidQuestions() {
		List<GoldQuestion> qs = GoldSet.load(Path.of("config/gold-questions.yml"));
		assertThat(qs).hasSize(10);
		assertThat(qs).extracting(GoldQuestion::id).containsExactly(1, 2, 3, 4, 5, 6, 7, 8, 9, 10);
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
