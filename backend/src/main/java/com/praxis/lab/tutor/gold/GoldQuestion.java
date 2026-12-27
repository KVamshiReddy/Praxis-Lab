package com.praxis.lab.tutor.gold;

import java.util.Map;

public record GoldQuestion(int id, String question, Type type, Map<String, String> expected, String sourceNote) {

	public enum Type {
		FIGURE, NARRATIVE, MATH, FALSE_PREMISE, REFUSE, ABSTAIN
	}

	public String expected(String key) {
		return expected.get(key);
	}

}
