package com.praxis.lab.tutor.gold;

import java.io.IOException;
import java.io.Reader;
import java.io.StringReader;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

import org.yaml.snakeyaml.LoaderOptions;
import org.yaml.snakeyaml.Yaml;
import org.yaml.snakeyaml.constructor.SafeConstructor;

/** Loads config/gold-questions.yml and checks each entry has what its type needs. */
public final class GoldSet {

	private GoldSet() {
	}

	public static List<GoldQuestion> load(Path file) {
		try (Reader r = Files.newBufferedReader(file, StandardCharsets.UTF_8)) {
			return parse(r);
		}
		catch (IOException e) {
			throw new UncheckedIOException("Cannot read gold questions from " + file.toAbsolutePath(), e);
		}
	}

	static List<GoldQuestion> parse(String yaml) {
		return parse(new StringReader(yaml));
	}

	@SuppressWarnings("unchecked")
	static List<GoldQuestion> parse(Reader yaml) {
		Object root = new Yaml(new SafeConstructor(new LoaderOptions())).load(yaml);
		if (!(root instanceof Map<?, ?> m) || !(m.get("questions") instanceof List<?> list)) {
			throw new IllegalArgumentException("gold-questions.yml: expected a 'questions' list");
		}
		List<GoldQuestion> out = new ArrayList<>();
		Set<Integer> ids = new HashSet<>();
		for (Object o : list) {
			Map<String, Object> e = (Map<String, Object>) o;
			int id = ((Number) required(e, "id", null)).intValue();
			if (!ids.add(id)) {
				throw new IllegalArgumentException("gold-questions.yml: duplicate id " + id);
			}
			GoldQuestion.Type type = GoldQuestion.Type
				.valueOf(String.valueOf(required(e, "type", id)).toUpperCase(Locale.ROOT));
			Map<String, String> expected = new LinkedHashMap<>();
			((Map<String, Object>) required(e, "expected", id)).forEach((k, v) -> expected.put(k, String.valueOf(v)));
			GoldQuestion q = new GoldQuestion(id, String.valueOf(required(e, "question", id)), type, expected,
					String.valueOf(required(e, "source_note", id)));
			for (String key : needs(type)) {
				if (q.expected(key) == null || q.expected(key).isBlank()) {
					throw new IllegalArgumentException("gold question " + id + " (" + type + ") needs expected." + key);
				}
			}
			out.add(q);
		}
		return List.copyOf(out);
	}

	private static List<String> needs(GoldQuestion.Type type) {
		return switch (type) {
			case FIGURE, MATH -> List.of("number", "form");
			case NARRATIVE -> List.of("section", "form");
			case FALSE_PREMISE -> List.of("note");
			case REFUSE, ABSTAIN -> List.of("status");
		};
	}

	private static Object required(Map<String, Object> e, String key, Integer id) {
		Object v = e.get(key);
		if (v == null) {
			throw new IllegalArgumentException("gold question " + (id == null ? "?" : id) + " is missing " + key);
		}
		return v;
	}

}
