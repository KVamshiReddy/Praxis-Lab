package com.praxis.lab.tutor;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.Test;

import com.praxis.lab.tutor.ReplyValidator.Problem;

class ReplyValidatorTest {

	@Test
	void acceptsSingleListedAndRangeCitations() {
		ReplyValidator.Result r = ReplyValidator.validate("A [1]. B [2, 3]. C [4-5][6].", 6);
		assertThat(r.valid()).isTrue();
		assertThat(r.cited()).containsExactly(1, 2, 3, 4, 5, 6);
	}

	@Test
	void rejects() {
		assertThat(ReplyValidator.validate("NOT_IN_BASE", 3).problem()).isEqualTo(Problem.NOT_IN_BASE);
		assertThat(ReplyValidator.validate("Partly [1]. NOT_IN_BASE", 3).problem()).isEqualTo(Problem.NOT_IN_BASE);
		assertThat(ReplyValidator.validate("  ", 3).problem()).isEqualTo(Problem.EMPTY);
		assertThat(ReplyValidator.validate("No citations here.", 3).problem()).isEqualTo(Problem.NO_CITATIONS);
		assertThat(ReplyValidator.validate("Fine [1] but [4].", 3).problem()).isEqualTo(Problem.UNKNOWN_CITATION);
		assertThat(ReplyValidator.validate("Zero [0].", 3).problem()).isEqualTo(Problem.UNKNOWN_CITATION);
		assertThat(ReplyValidator.validate("Range [1-9].", 3).problem()).isEqualTo(Problem.UNKNOWN_CITATION);
	}

}
