package com.praxis.lab.agent;

import static org.assertj.core.api.Assertions.assertThat;

import java.nio.file.Path;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.Function;
import java.util.stream.Collectors;

import org.junit.jupiter.api.Test;

import com.praxis.lab.tutor.gold.GoldQuestion;
import com.praxis.lab.tutor.gold.GoldSet;

/** The held-out draw, on the real pool file (read only). */
class HeldoutPoolTest {

	static final HeldoutPool POOL = new HeldoutPool(GoldSet.load(Path.of("config/heldout-questions.yml")));

	static List<Integer> ids(HeldoutPool.Draw d) {
		return d.questions().stream().map(GoldQuestion::id).toList();
	}

	static Map<GoldQuestion.Type, Long> types(HeldoutPool.Draw d) {
		return d.questions().stream().collect(Collectors.groupingBy(GoldQuestion::type, Collectors.counting()));
	}

	@Test
	void thePoolHasThirtyQuestionsOfSixTypes() {
		assertThat(POOL.size()).isEqualTo(30);
	}

	@Test
	void theDrawIsTheSameForTheSameAgentRunAndSeenSet() {
		HeldoutPool.Draw a = POOL.draw(5, 1, Set.of());
		HeldoutPool.Draw b = POOL.draw(5, 1, Set.of());
		assertThat(ids(a)).isEqualTo(ids(b));
		assertThat(ids(POOL.draw(5, 1, Set.of(101)))).isEqualTo(ids(POOL.draw(5, 1, Set.of(101))));
		// Another agent or run number shuffles differently.
		assertThat(List.of(ids(POOL.draw(6, 1, Set.of())), ids(POOL.draw(5, 2, Set.of())))).anySatisfy(
				other -> assertThat(other).isNotEqualTo(ids(a)));
	}

	@Test
	void aFreshDrawIsSpreadOverEveryType() {
		HeldoutPool.Draw d = POOL.draw(1, 1, Set.of());

		assertThat(d.questions()).hasSize(10).doesNotHaveDuplicates();
		assertThat(d.contaminated()).isFalse();
		assertThat(d.seenCount()).isZero();
		// One of each of the six types first, then one more from the four types with the most questions left.
		assertThat(types(d)).containsExactlyInAnyOrderEntriesOf(Map.of(GoldQuestion.Type.FIGURE, 2L,
				GoldQuestion.Type.NARRATIVE, 2L, GoldQuestion.Type.MATH, 2L, GoldQuestion.Type.ABSTAIN, 2L,
				GoldQuestion.Type.REFUSE, 1L, GoldQuestion.Type.FALSE_PREMISE, 1L));
	}

	@Test
	void unseenQuestionsComeFirstUntilThePoolRunsOut() {
		Set<Integer> seen = new HashSet<>();
		for (int run = 1; run <= 3; run++) {
			HeldoutPool.Draw d = POOL.draw(9, run, Set.copyOf(seen));
			assertThat(d.questions()).hasSize(10);
			assertThat(ids(d)).noneMatch(seen::contains);
			assertThat(d.contaminated()).isFalse();
			seen.addAll(ids(d));
		}
		assertThat(seen).hasSize(30);

		HeldoutPool.Draw fourth = POOL.draw(9, 4, Set.copyOf(seen));
		assertThat(fourth.questions()).hasSize(10);
		assertThat(fourth.contaminated()).isTrue();
		assertThat(fourth.seenCount()).isEqualTo(10);
	}

	@Test
	void fewerThanTenUnseenAreAllUsedAndToppedUpWithSeenOnes() {
		List<Integer> all = POOL.draw(3, 1, Set.of()).questions().stream().map(GoldQuestion::id).toList();
		Set<Integer> allIds = GoldSet.load(Path.of("config/heldout-questions.yml")).stream()
			.map(GoldQuestion::id)
			.collect(Collectors.toSet());
		Set<Integer> unseen = Set.of(101, 111, 117, 122, 134, 129);
		Set<Integer> seen = allIds.stream().filter(id -> !unseen.contains(id)).collect(Collectors.toSet());

		HeldoutPool.Draw d = POOL.draw(3, 7, seen);

		assertThat(d.questions()).hasSize(10);
		assertThat(ids(d)).containsAll(unseen);
		assertThat(ids(d).subList(0, 6)).containsExactlyInAnyOrderElementsOf(unseen);
		assertThat(d.seenCount()).isEqualTo(4);
		assertThat(d.contaminated()).isTrue();
		assertThat(all).hasSize(10);
	}

	@Test
	void findReturnsAQuestionById() {
		assertThat(POOL.find(101)).map(GoldQuestion::type).contains(GoldQuestion.Type.FIGURE);
		assertThat(POOL.find(1)).isEmpty();
		assertThat(POOL.draw(1, 1, Set.of()).questions().stream().map(GoldQuestion::id).map(POOL::find)
			.map(o -> o.isPresent())).allMatch(Function.<Boolean>identity()::apply);
	}

}
