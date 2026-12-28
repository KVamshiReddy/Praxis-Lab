package com.praxis.lab.retrieval;

import java.io.IOException;
import java.io.Reader;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Collectors;

import org.yaml.snakeyaml.LoaderOptions;
import org.yaml.snakeyaml.Yaml;
import org.yaml.snakeyaml.constructor.SafeConstructor;

/** Finds which configured companies a question mentions (aliases come from config/companies.yml). */
public final class CompanyResolver {

	public record Company(String name, String registryName, List<String> aliases) {
	}

	/** companies: in order of first mention. searchText: the question with company names and comparison words removed. */
	public record Resolution(List<Company> companies, String searchText) {
	}

	private record AliasPattern(Company company, Pattern pattern, int length) {
	}

	private final List<Company> companies;
	private final List<AliasPattern> patterns;
	private final Pattern comparisonWords;

	CompanyResolver(List<Company> companies, Set<String> comparisonWords) {
		this.companies = List.copyOf(companies);
		List<AliasPattern> ps = new ArrayList<>();
		for (Company c : companies) {
			for (String alias : c.aliases()) {
				boolean caseSensitive = alias.chars().noneMatch(Character::isLowerCase);
				String regex = "(?<![\\p{L}\\p{N}&])" + Pattern.quote(alias) + "(?:['’]s)?(?![\\p{L}\\p{N}&])";
				ps.add(new AliasPattern(c, Pattern.compile(regex, caseSensitive ? 0 : Pattern.CASE_INSENSITIVE
						| Pattern.UNICODE_CASE), alias.length()));
			}
		}
		ps.sort(Comparator.comparingInt(AliasPattern::length).reversed()); // "JPMorgan Chase" before "Chase"
		this.patterns = List.copyOf(ps);
		this.comparisonWords = comparisonWords.isEmpty() ? null
				: Pattern.compile("(?i)\\b(?:" + comparisonWords.stream().map(Pattern::quote)
					.collect(Collectors.joining("|")) + ")\\b");
	}

	public static CompanyResolver load(Path file) {
		try (Reader r = Files.newBufferedReader(file, StandardCharsets.UTF_8)) {
			return parse(r);
		}
		catch (IOException e) {
			throw new UncheckedIOException("Cannot read company aliases from " + file.toAbsolutePath(), e);
		}
	}

	@SuppressWarnings("unchecked")
	static CompanyResolver parse(Reader yamlText) {
		Map<String, Object> root = new Yaml(new SafeConstructor(new LoaderOptions())).load(yamlText);
		List<Company> companies = new ArrayList<>();
		List<String> segments = new ArrayList<>();
		for (Map<String, Object> m : (List<Map<String, Object>>) root.getOrDefault("companies", List.of())) {
			String name = require(m, "name");
			List<String> aliases = new ArrayList<>(((List<Object>) m.getOrDefault("aliases", List.of())).stream()
				.map(String::valueOf).toList());
			if (!aliases.contains(name)) {
				aliases.add(name);
			}
			companies.add(new Company(name, require(m, "registry-name"), List.copyOf(aliases)));
			((List<Object>) m.getOrDefault("segments", List.of())).stream().map(String::valueOf).map(String::strip)
				.filter(x -> !x.isEmpty()).forEach(segments::add);
		}
		Set<String> words = ((List<Object>) root.getOrDefault("comparison-words", List.of())).stream()
			.map(String::valueOf).collect(Collectors.toSet());
		CompanyResolver resolver = new CompanyResolver(companies, words);
		resolver.segments = List.copyOf(segments);
		return resolver;
	}

	private List<String> segments = List.of();

	/** Every company's reportable segment names from companies.yml. */
	public List<String> segments() {
		return segments;
	}

	private static String require(Map<String, Object> m, String key) {
		Object v = m.get(key);
		if (v == null || String.valueOf(v).isBlank()) {
			throw new IllegalArgumentException("companies.yml: entry missing '" + key + "': " + m);
		}
		return String.valueOf(v).strip();
	}

	public List<Company> all() {
		return companies;
	}

	/** Looks up a company by its name, registry name or any alias, ignoring case. */
	public Optional<Company> find(String nameOrAlias) {
		String k = nameOrAlias.strip().toLowerCase(Locale.ROOT);
		return companies.stream()
			.filter(c -> c.name().toLowerCase(Locale.ROOT).equals(k) || c.registryName().toLowerCase(Locale.ROOT).equals(k)
					|| c.aliases().stream().anyMatch(a -> a.toLowerCase(Locale.ROOT).equals(k)))
			.findFirst();
	}

	public Resolution resolve(String question) {
		if (question == null) {
			return new Resolution(List.of(), "");
		}
		boolean[] taken = new boolean[question.length()];
		Map<Company, Integer> firstMention = new LinkedHashMap<>();
		for (AliasPattern ap : patterns) {
			Matcher m = ap.pattern().matcher(question);
			while (m.find()) {
				if (anyTaken(taken, m.start(), m.end())) {
					continue;
				}
				for (int i = m.start(); i < m.end(); i++) {
					taken[i] = true;
				}
				firstMention.merge(ap.company(), m.start(), Math::min);
			}
		}
		StringBuilder rest = new StringBuilder();
		for (int i = 0; i < question.length(); i++) {
			rest.append(taken[i] ? ' ' : question.charAt(i));
		}
		String text = rest.toString();
		if (!firstMention.isEmpty() && comparisonWords != null) {
			text = comparisonWords.matcher(text).replaceAll(" ");
		}
		List<Company> ordered = firstMention.entrySet().stream()
			.sorted(Map.Entry.comparingByValue()).map(Map.Entry::getKey).toList();
		return new Resolution(ordered, text.replaceAll("\\s+", " ").strip());
	}

	private static boolean anyTaken(boolean[] taken, int from, int to) {
		for (int i = from; i < to; i++) {
			if (taken[i]) {
				return true;
			}
		}
		return false;
	}

}
