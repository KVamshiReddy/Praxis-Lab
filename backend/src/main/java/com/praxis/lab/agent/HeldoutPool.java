package com.praxis.lab.agent;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.Deque;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Random;
import java.util.Set;

import com.praxis.lab.tutor.gold.GoldQuestion;

/**
 * The held-out pool (config/heldout-questions.yml) used to test student agents. It is never used to tune the tutor.
 * Only questions and types leave this class before a run is done; expected answers are revealed by the run service
 * once a run is DONE.
 */
public class HeldoutPool {

	public static final int DRAW_SIZE = 10;

	/** The questions of one run. seen: how many of them this agent had already seen in an earlier run. */
	public record Draw(List<GoldQuestion> questions, int seenCount) {

		public boolean contaminated() {
			return seenCount > 0;
		}

	}

	private final List<GoldQuestion> questions;

	public HeldoutPool(List<GoldQuestion> questions) {
		this.questions = List.copyOf(questions);
	}

	public int size() {
		return questions.size();
	}

	public Optional<GoldQuestion> find(int id) {
		return questions.stream().filter(q -> q.id() == id).findFirst();
	}

	/**
	 * Up to {@value #DRAW_SIZE} questions, the same for the same agent, run number and seen set. Unseen questions come
	 * first. Picks go round the question types, one per type per round, types with more questions left first, so the
	 * draw is spread over figure, narrative, math, abstain, refuse and false premise questions. If fewer than
	 * {@value #DRAW_SIZE} unseen questions are left, the draw is topped up with seen ones the same way and counts them.
	 */
	public Draw draw(long agentId, int runNumber, Set<Integer> seen) {
		Random random = new Random(seed(agentId, runNumber));
		Map<GoldQuestion.Type, Deque<GoldQuestion>> unseen = new EnumMap<>(GoldQuestion.Type.class);
		Map<GoldQuestion.Type, Deque<GoldQuestion>> seenByType = new EnumMap<>(GoldQuestion.Type.class);
		for (GoldQuestion.Type type : GoldQuestion.Type.values()) {
			List<GoldQuestion> u = new ArrayList<>();
			List<GoldQuestion> s = new ArrayList<>();
			for (GoldQuestion q : questions) {
				if (q.type() == type) {
					(seen.contains(q.id()) ? s : u).add(q);
				}
			}
			u.sort(Comparator.comparingInt(GoldQuestion::id));
			s.sort(Comparator.comparingInt(GoldQuestion::id));
			Collections.shuffle(u, random);
			Collections.shuffle(s, random);
			unseen.put(type, new ArrayDeque<>(u));
			seenByType.put(type, new ArrayDeque<>(s));
		}
		List<GoldQuestion> picked = new ArrayList<>();
		roundRobin(unseen, picked);
		int fromUnseen = picked.size();
		roundRobin(seenByType, picked);
		return new Draw(List.copyOf(picked), picked.size() - fromUnseen);
	}

	private static void roundRobin(Map<GoldQuestion.Type, Deque<GoldQuestion>> pools, List<GoldQuestion> picked) {
		while (picked.size() < DRAW_SIZE) {
			List<GoldQuestion.Type> order = pools.entrySet().stream()
				.filter(e -> !e.getValue().isEmpty())
				.sorted(Comparator.<Map.Entry<GoldQuestion.Type, Deque<GoldQuestion>>>comparingInt(e -> -e.getValue().size())
					.thenComparing(Map.Entry::getKey))
				.map(Map.Entry::getKey)
				.toList();
			if (order.isEmpty()) {
				return;
			}
			for (GoldQuestion.Type t : order) {
				if (picked.size() == DRAW_SIZE) {
					return;
				}
				picked.add(pools.get(t).poll());
			}
		}
	}

	static long seed(long agentId, int runNumber) {
		return agentId * 1_000_003L + runNumber;
	}

}
