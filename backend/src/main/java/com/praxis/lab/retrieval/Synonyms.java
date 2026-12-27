package com.praxis.lab.retrieval;

import java.io.IOException;
import java.io.Reader;
import java.io.StringReader;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

import org.yaml.snakeyaml.LoaderOptions;
import org.yaml.snakeyaml.Yaml;
import org.yaml.snakeyaml.constructor.SafeConstructor;

/**
 * Search synonyms from config/synonyms.yml: a question word, or a two-word phrase such as "net sales", also matches
 * the listed alternatives. Alternatives with several words are matched as phrases.
 */
public final class Synonyms {

	public static final Synonyms NONE = new Synonyms(Map.of());

	private final Map<String, List<String>> map;

	Synonyms(Map<String, List<String>> map) {
		this.map = Map.copyOf(map);
	}

	public static Synonyms load(Path file) {
		try (Reader r = Files.newBufferedReader(file, StandardCharsets.UTF_8)) {
			return parse(r);
		}
		catch (IOException e) {
			throw new UncheckedIOException("Cannot read search synonyms from " + file.toAbsolutePath(), e);
		}
	}

	static Synonyms parse(String yaml) {
		return parse(new StringReader(yaml));
	}

	@SuppressWarnings("unchecked")
	static Synonyms parse(Reader yaml) {
		Object root = new Yaml(new SafeConstructor(new LoaderOptions())).load(yaml);
		Map<String, List<String>> m = new HashMap<>();
		if (root instanceof Map<?, ?> rm) {
			for (Map.Entry<?, ?> e : rm.entrySet()) {
				if (!(e.getValue() instanceof List<?> alts)) {
					throw new IllegalArgumentException("synonyms.yml: '" + e.getKey() + "' must map to a list");
				}
				m.put(String.valueOf(e.getKey()).strip().toLowerCase(Locale.ROOT),
						alts.stream().map(String::valueOf).map(String::strip).filter(a -> !a.isEmpty()).toList());
			}
		}
		return new Synonyms(m);
	}

	/** True if the word or phrase has an entry. */
	public boolean has(String wordOrPhrase) {
		return map.containsKey(wordOrPhrase.toLowerCase(Locale.ROOT));
	}

	/** Alternatives for a word (not including the word itself); empty if none. */
	public List<String> of(String word) {
		return map.getOrDefault(word.toLowerCase(Locale.ROOT), List.of());
	}

}
