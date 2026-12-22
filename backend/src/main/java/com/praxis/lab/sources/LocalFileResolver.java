package com.praxis.lab.sources;

import java.util.ArrayList;
import java.util.Collection;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;
import java.util.TreeSet;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Matches registry rows to files on disk. Pure logic over a list of file names, so it is testable without disk.
 * <ol>
 * <li>If the generated name exists, use it.</li>
 * <li>Otherwise, if exactly one file starts with the row's two-digit prefix ("01-"), use that file.</li>
 * <li>Otherwise (no file, or several), keep the generated name and report it.</li>
 * </ol>
 */
public final class LocalFileResolver {

	private static final Pattern PREFIX = Pattern.compile("^(\\d{2})-");

	public enum Match { EXACT, PREFIX, MISSING, AMBIGUOUS }

	public record Resolution(int registryNo, String generatedName, String filename, Match match,
			List<String> candidates) {
	}

	public record Report(List<Resolution> resolutions, List<String> unmatchedFiles) {

		public List<Resolution> with(Match m) {
			return resolutions.stream().filter(r -> r.match() == m).toList();
		}

	}

	private LocalFileResolver() {
	}

	public static Report resolve(Collection<RegistryEntry> entries, Collection<String> filesOnDisk) {
		Set<String> files = new TreeSet<>(filesOnDisk);
		Map<String, List<String>> byPrefix = new TreeMap<>();
		for (String f : files) {
			Matcher m = PREFIX.matcher(f);
			if (m.find()) {
				byPrefix.computeIfAbsent(m.group(1), k -> new ArrayList<>()).add(f);
			}
		}

		Set<String> claimed = new TreeSet<>();
		List<Resolution> out = new ArrayList<>();
		for (RegistryEntry e : entries) {
			String generated = e.localFilename();
			String prefix = String.format("%02d", e.registryNo());
			List<String> candidates = byPrefix.getOrDefault(prefix, List.of());
			Resolution r;
			if (files.contains(generated)) {
				r = new Resolution(e.registryNo(), generated, generated, Match.EXACT, List.of(generated));
			}
			else if (candidates.size() == 1) {
				r = new Resolution(e.registryNo(), generated, candidates.get(0), Match.PREFIX, candidates);
			}
			else if (candidates.isEmpty()) {
				r = new Resolution(e.registryNo(), generated, generated, Match.MISSING, List.of());
			}
			else {
				r = new Resolution(e.registryNo(), generated, generated, Match.AMBIGUOUS, List.copyOf(candidates));
			}
			claimed.addAll(r.candidates());
			out.add(r);
		}

		List<String> unmatched = files.stream().filter(f -> !claimed.contains(f)).toList();
		return new Report(out, unmatched);
	}

}
