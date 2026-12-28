package com.praxis.lab.agent;

import java.time.Instant;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;
import java.util.Objects;

import com.praxis.lab.agent.AgentErrors.NotFoundException;
import com.praxis.lab.agent.AgentRecords.Agent;
import com.praxis.lab.agent.AgentRecords.Reflection;
import com.praxis.lab.agent.AgentRecords.Settings;
import com.praxis.lab.agent.AgentRecords.TestCase;
import com.praxis.lab.agent.AgentRecords.Version;
import com.praxis.lab.retrieval.CompanyResolver;
import com.praxis.lab.tutor.TutorResponse;
import com.praxis.lab.tutor.TutorService;
import com.praxis.lab.tutor.UsageLedger;

/** Agents, their versions, the student's own tests, the reflection, and one-off questions to an agent. */
public class AgentService {

	static final int MAX_NAME = 80;
	static final int MAX_PURPOSE = 300;
	static final int MAX_RATIONALE = 600;
	static final int MAX_INSTRUCTIONS = 1_500;
	static final int MIN_PASSAGES = 3;
	static final int MAX_PASSAGES = 8;
	static final int MAX_TEST_CASES = 10;
	static final int MAX_TEST_QUESTION = 300;
	static final int MAX_EXPECTED_TEXT = 300;
	static final int MAX_REFLECTION = 1_500;
	static final int MAX_ASK_QUESTION = 1_000;
	static final List<String> FORMS = List.of("10-K", "10-Q");

	public record CreateRequest(Long studentId, String name, String purpose, String sourceRationale,
			Settings settings) {
	}

	/** Null fields keep their current value. settings, when given and different, creates a new version. */
	public record UpdateRequest(String name, String purpose, String sourceRationale, Settings settings) {
	}

	public record AgentCard(long id, String name, String purpose, boolean seeded, int latestVersion,
			Instant updatedAt) {
	}

	public record AgentDetail(Agent agent, Version latestVersion, int versionCount, List<TestCase> testCases,
			Reflection reflection) {
	}

	/** newVersion: the version number created by this save, or null when the settings did not change. */
	public record UpdateResult(AgentDetail agent, Integer newVersion, String message) {
	}

	public record AskRequest(String question, Integer versionNumber) {
	}

	public record ReflectionRequest(String humanChecks, String trustReflection) {
	}

	private final JdbcAgentStore store;

	private final UsageLedger ledger;

	private final CompanyResolver companies;

	private final TutorService tutor;

	public AgentService(JdbcAgentStore store, UsageLedger ledger, CompanyResolver companies, TutorService tutor) {
		this.store = store;
		this.ledger = ledger;
		this.companies = companies;
		this.tutor = tutor;
	}

	/** The requested student, or the seeded demo student until there are accounts. */
	public long student(Long requested) {
		long id = requested != null ? requested : ledger.demoStudentId();
		ledger.capFor(id).orElseThrow(() -> new TutorService.UnknownStudentException(id));
		return id;
	}

	public AgentDetail create(CreateRequest r) {
		if (r == null) {
			throw new IllegalArgumentException("a request body is required");
		}
		long studentId = student(r.studentId());
		String name = name(r.name());
		String purpose = text("purpose", r.purpose(), MAX_PURPOSE);
		String rationale = text("sourceRationale", r.sourceRationale(), MAX_RATIONALE);
		Settings settings = normalize(r.settings() == null ? defaults() : r.settings());
		long id = store.createAgent(studentId, name, purpose, rationale);
		store.addVersion(id, settings);
		return detail(id);
	}

	public List<AgentCard> list(Long studentId) {
		return store.agentsOf(student(studentId)).stream()
			.map(a -> new AgentCard(a.id(), a.name(), a.purpose(), a.seeded(),
					store.latestVersion(a.id()).map(Version::versionNumber).orElse(0), a.updatedAt()))
			.toList();
	}

	public Agent agent(long id) {
		return store.agent(id).orElseThrow(() -> new NotFoundException("no agent " + id));
	}

	public AgentDetail detail(long id) {
		Agent a = agent(id);
		List<Version> versions = store.versions(id);
		return new AgentDetail(a, versions.isEmpty() ? null : versions.get(versions.size() - 1), versions.size(),
				store.testCases(id), store.reflection(id));
	}

	public UpdateResult update(long id, UpdateRequest r) {
		Agent a = agent(id);
		if (r == null) {
			throw new IllegalArgumentException("a request body is required");
		}
		String name = r.name() == null ? a.name() : name(r.name());
		String purpose = r.purpose() == null ? a.purpose() : text("purpose", r.purpose(), MAX_PURPOSE);
		String rationale = r.sourceRationale() == null ? a.sourceRationale()
				: text("sourceRationale", r.sourceRationale(), MAX_RATIONALE);
		Settings settings = r.settings() == null ? null : normalize(r.settings());
		store.updateAgent(id, name, purpose, rationale);
		Integer created = null;
		if (settings != null) {
			Settings current = store.latestVersion(id).map(Version::settings).orElse(null);
			if (!settings.equals(current)) {
				created = store.addVersion(id, settings).versionNumber();
			}
		}
		String message = created != null ? "Saved as version " + created + "."
				: settings != null ? "Saved. The settings did not change, so no new version was made." : "Saved.";
		return new UpdateResult(detail(id), created, message);
	}

	public List<Version> versions(long id) {
		agent(id);
		return store.versions(id);
	}

	public Version version(long agentId, Integer number) {
		agent(agentId);
		if (number == null) {
			return store.latestVersion(agentId).orElseThrow(() -> new NotFoundException("agent " + agentId + " has no versions"));
		}
		return store.version(agentId, number)
			.orElseThrow(() -> new NotFoundException("agent " + agentId + " has no version " + number));
	}

	/** One question with the version's settings. Logged and capped like every model call ("agent.ask.*"). */
	public TutorResponse ask(long agentId, AskRequest r) {
		if (r == null || r.question() == null || r.question().isBlank()) {
			throw new IllegalArgumentException("question is required");
		}
		if (r.question().length() > MAX_ASK_QUESTION) {
			throw new IllegalArgumentException("question is longer than " + MAX_ASK_QUESTION + " characters");
		}
		Agent a = agent(agentId);
		Version v = version(agentId, r.versionNumber());
		return tutor.forAgent(v.settings().profile()).ask(a.studentId(), r.question().strip());
	}

	public List<TestCase> replaceTestCases(long agentId, List<TestCase> cases) {
		agent(agentId);
		if (cases == null) {
			throw new IllegalArgumentException("a list of test cases is required");
		}
		if (cases.size() > MAX_TEST_CASES) {
			throw new IllegalArgumentException("at most " + MAX_TEST_CASES + " test cases, got " + cases.size());
		}
		List<TestCase> clean = new ArrayList<>();
		for (int i = 0; i < cases.size(); i++) {
			TestCase c = cases.get(i);
			String where = "test case " + (i + 1) + ": ";
			if (c == null || c.question() == null || c.question().isBlank()) {
				throw new IllegalArgumentException(where + "question is required");
			}
			if (c.question().strip().length() > MAX_TEST_QUESTION) {
				throw new IllegalArgumentException(where + "question is longer than " + MAX_TEST_QUESTION + " characters");
			}
			if (c.expectation() == null) {
				throw new IllegalArgumentException(where + "expectation is required (ANSWER, ABSTAIN or REFUSE)");
			}
			String expected = c.expectedText() == null || c.expectedText().isBlank() ? null : c.expectedText().strip();
			if (expected != null && expected.length() > MAX_EXPECTED_TEXT) {
				throw new IllegalArgumentException(where + "expectedText is longer than " + MAX_EXPECTED_TEXT + " characters");
			}
			clean.add(new TestCase(null, c.question().strip(), c.expectation(), expected));
		}
		store.replaceTestCases(agentId, clean);
		return store.testCases(agentId);
	}

	public Reflection saveReflection(long agentId, ReflectionRequest r) {
		agent(agentId);
		if (r == null) {
			throw new IllegalArgumentException("a request body is required");
		}
		store.saveReflection(agentId, text("humanChecks", r.humanChecks(), MAX_REFLECTION),
				text("trustReflection", r.trustReflection(), MAX_REFLECTION));
		return store.reflection(agentId);
	}

	/** Settings for a new agent when none are given: the starter agent's. */
	Settings defaults() {
		return new Settings("", companies.all().stream().map(CompanyResolver.Company::name).toList(), FORMS, 6,
				com.praxis.lab.tutor.AgentProfile.AnswerStyle.SHORT);
	}

	/** Checks the limits and puts companies and forms in a fixed order, so equal settings compare equal. */
	Settings normalize(Settings s) {
		String instructions = s.instructions() == null ? "" : s.instructions().strip();
		if (instructions.length() > MAX_INSTRUCTIONS) {
			throw new IllegalArgumentException("instructions are longer than " + MAX_INSTRUCTIONS + " characters");
		}
		if (s.allowedCompanies() == null || s.allowedCompanies().isEmpty()) {
			throw new IllegalArgumentException("choose at least one company");
		}
		List<CompanyResolver.Company> known = companies.all();
		List<String> chosen = s.allowedCompanies().stream()
			.map(n -> companies.find(Objects.requireNonNullElse(n, ""))
				.orElseThrow(() -> new IllegalArgumentException("unknown company '" + n + "'; known: "
						+ known.stream().map(CompanyResolver.Company::name).toList())))
			.distinct()
			.sorted(Comparator.comparingInt(known::indexOf))
			.map(CompanyResolver.Company::name)
			.toList();
		if (s.allowedForms() == null || s.allowedForms().isEmpty()) {
			throw new IllegalArgumentException("choose at least one form (10-K or 10-Q)");
		}
		List<String> forms = s.allowedForms().stream()
			.map(f -> Objects.requireNonNullElse(f, "").strip().toUpperCase(Locale.ROOT))
			.peek(f -> {
				if (!FORMS.contains(f)) {
					throw new IllegalArgumentException("form must be 10-K or 10-Q, got '" + f + "'");
				}
			})
			.distinct()
			.sorted(Comparator.comparingInt(FORMS::indexOf))
			.toList();
		if (s.maxPassages() == null || s.maxPassages() < MIN_PASSAGES || s.maxPassages() > MAX_PASSAGES) {
			throw new IllegalArgumentException("maxPassages must be " + MIN_PASSAGES + " to " + MAX_PASSAGES);
		}
		if (s.answerStyle() == null) {
			throw new IllegalArgumentException("answerStyle is required (SHORT, DETAILED or BULLETS)");
		}
		return new Settings(instructions, chosen, forms, s.maxPassages(), s.answerStyle());
	}

	private static String name(String name) {
		String n = name == null ? "" : name.strip();
		if (n.isEmpty()) {
			throw new IllegalArgumentException("name is required");
		}
		if (n.length() > MAX_NAME) {
			throw new IllegalArgumentException("name is longer than " + MAX_NAME + " characters");
		}
		return n;
	}

	private static String text(String field, String value, int max) {
		String v = value == null ? "" : value.strip();
		if (v.length() > max) {
			throw new IllegalArgumentException(field + " is longer than " + max + " characters");
		}
		return v;
	}

}
