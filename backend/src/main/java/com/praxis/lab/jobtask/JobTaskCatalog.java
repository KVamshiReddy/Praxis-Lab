package com.praxis.lab.jobtask;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;

import org.yaml.snakeyaml.LoaderOptions;
import org.yaml.snakeyaml.Yaml;
import org.yaml.snakeyaml.constructor.SafeConstructor;

/** The job tasks, read once from config/job-tasks.yml. */
public final class JobTaskCatalog {

	static final Set<String> UNITS = Set.of("million", "usd", "percent");

	private final List<JobTask> tasks;

	public JobTaskCatalog(List<JobTask> tasks) {
		this.tasks = List.copyOf(tasks);
	}

	public List<JobTask> all() {
		return tasks;
	}

	public Optional<JobTask> find(String id) {
		return tasks.stream().filter(t -> t.id().equalsIgnoreCase(id)).findFirst();
	}

	public static JobTaskCatalog load(Path file) {
		try {
			return parse(Files.readString(file, StandardCharsets.UTF_8));
		}
		catch (IOException e) {
			throw new UncheckedIOException("cannot read job tasks " + file, e);
		}
	}

	static JobTaskCatalog parse(String yaml) {
		Object root = new Yaml(new SafeConstructor(new LoaderOptions())).load(yaml);
		if (!(root instanceof List<?> list)) {
			throw new IllegalArgumentException("job tasks file must be a list of tasks");
		}
		List<JobTask> tasks = new ArrayList<>();
		Set<String> taskIds = new HashSet<>();
		Set<String> checkIds = new HashSet<>();
		for (Object o : list) {
			Map<?, ?> m = (Map<?, ?>) o;
			String id = required(m, "id");
			if (!taskIds.add(id)) {
				throw new IllegalArgumentException("duplicate task id " + id);
			}
			List<JobTask.Check> checks = new ArrayList<>();
			for (Object c : (List<?>) m.get("checks")) {
				Map<?, ?> cm = (Map<?, ?>) c;
				String checkId = required(cm, "id");
				if (!checkIds.add(checkId)) {
					throw new IllegalArgumentException("duplicate check id " + checkId);
				}
				String number = optional(cm, "number");
				String unit = optional(cm, "unit");
				String expected = optional(cm, "expected");
				if (number == null && expected == null) {
					throw new IllegalArgumentException(checkId + ": a check needs number or expected");
				}
				if (number != null && (unit == null || !UNITS.contains(unit))) {
					throw new IllegalArgumentException(checkId + ": unit must be one of " + UNITS);
				}
				checks.add(new JobTask.Check(checkId, required(cm, "label"), number, unit, expected,
						required(cm, "source_note")));
			}
			List<JobTask.Trap> traps = new ArrayList<>();
			for (Object t : (List<?>) m.get("traps")) {
				Map<?, ?> tm = (Map<?, ?>) t;
				List<String> keywords = ((List<?>) tm.get("keywords")).stream().map(k -> k.toString().strip()).toList();
				traps.add(new JobTask.Trap(required(tm, "text"), required(tm, "notice"), keywords));
			}
			List<String> companies = ((List<?>) m.get("companies")).stream().map(Object::toString).toList();
			// A brief is wrapped in the file; join its lines, keeping blank-line paragraph breaks.
			String brief = required(m, "brief").strip().replaceAll("(?<!\n)\n(?!\n)", " ");
			tasks.add(new JobTask(id, required(m, "title"), brief, companies, checks, traps));
		}
		return new JobTaskCatalog(tasks);
	}

	private static String required(Map<?, ?> m, String key) {
		String v = optional(m, key);
		if (v == null || v.isBlank()) {
			throw new IllegalArgumentException("missing " + key + " in " + m.get("id"));
		}
		return v;
	}

	private static String optional(Map<?, ?> m, String key) {
		Object v = m.get(key);
		return v == null ? null : v.toString().strip();
	}

}
