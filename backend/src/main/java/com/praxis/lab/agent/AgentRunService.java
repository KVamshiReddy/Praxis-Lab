package com.praxis.lab.agent;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.Instant;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.Executor;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import com.praxis.lab.agent.AgentErrors.CapExceededException;
import com.praxis.lab.agent.AgentErrors.ConflictException;
import com.praxis.lab.agent.AgentErrors.NotFoundException;
import com.praxis.lab.agent.AgentRecords.Agent;
import com.praxis.lab.agent.AgentRecords.Expectation;
import com.praxis.lab.agent.AgentRecords.FailureTag;
import com.praxis.lab.agent.AgentRecords.Run;
import com.praxis.lab.agent.AgentRecords.RunItem;
import com.praxis.lab.agent.AgentRecords.RunKind;
import com.praxis.lab.agent.AgentRecords.RunStatus;
import com.praxis.lab.agent.AgentRecords.TestCase;
import com.praxis.lab.agent.AgentRecords.Version;
import com.praxis.lab.agent.JdbcAgentStore.ItemResult;
import com.praxis.lab.agent.JdbcAgentStore.NewItem;
import com.praxis.lab.tutor.TutorResponse;
import com.praxis.lab.tutor.TutorService;
import com.praxis.lab.tutor.UsageLedger;
import com.praxis.lab.tutor.gold.GoldQuestion;

/**
 * Runs an agent version on the student's own tests or on unseen held-out questions, scores each answer, and keeps
 * the held-out discipline: unseen questions first, seen ones recorded, expected answers shown only once a run is
 * DONE. Every question goes through the tutor pipeline, so every model call is logged and capped.
 */
public class AgentRunService {

	static final BigDecimal GAP_WARNING_POINTS = new BigDecimal("15");
	static final int MAX_FAILURE_EXPLANATION = 600;
	static final String HELDOUT_REF = "heldout-";
	static final String CASE_REF = "case-";

	private static final Logger log = LoggerFactory.getLogger(AgentRunService.class);

	public record StartRequest(RunKind kind) {
	}

	/**
	 * What a run would cost, shown before the student starts it. typicalUsd is the logged average per question times
	 * the number of questions (null before any question was logged); maxUsd assumes every question needs a retry and
	 * uses the full output limit, and is what the cap check uses.
	 */
	public record Estimate(RunKind kind, int versionNumber, int questionCount, BigDecimal typicalUsd,
			BigDecimal maxUsd, BigDecimal usedUsd, BigDecimal capUsd, BigDecimal remainingUsd, boolean allowed,
			String message, Integer unseenLeft, Integer seenInDraw) {
	}

	/** One question of a run as shown to the browser. See {@link #view(Run, RunItem)} for what is hidden. */
	public record ItemView(long id, int position, String questionRef, String questionType, String questionText,
			Expectation expectation, String expectedText, String answerText, String status, String reason,
			List<Long> citationChunkIds, Boolean passed, String scoreNote, FailureTag failureTag,
			String failureExplanation, BigDecimal costUsd, boolean outOfScope) {
	}

	public record RunLine(long id, long agentId, int versionNumber, RunKind kind, int runNumber, RunStatus status,
			String statusMessage, Instant startedAt, Instant finishedAt, int questionCount, int answeredCount,
			int passedCount, int needsCheckCount, BigDecimal passRate, BigDecimal costUsd, BigDecimal estimatedMaxUsd,
			boolean contaminated, int seenCount, String contaminatedNote, int outOfScopeCount) {
	}

	/** expectedHidden: true while a held-out run is not DONE; expected answers and score notes are left out. */
	public record RunView(RunLine run, boolean expectedHidden, List<ItemView> items) {
	}

	public record FailureRequest(FailureTag failureTag, String failureExplanation) {
	}

	public enum Change {
		FIXED, BROKE, STILL_PASSING, STILL_FAILING, NEEDS_CHECK, ONLY_IN_A, ONLY_IN_B
	}

	public record CompareRow(String questionText, Boolean passedA, Boolean passedB, boolean changed, Change change) {
	}

	public record CompareTotals(int fixed, int broke, int stillPassing, int stillFailing, int needsCheck, int onlyInA,
			int onlyInB) {
	}

	public record Comparison(RunLine runA, RunLine runB, List<CompareRow> rows, CompareTotals totals, String note) {
	}

	public record FailureCounts(int failed, int tagged, int explained) {
	}

	public record Summary(long agentId, int versionCount, RunLine latestOwnRun, RunLine latestHeldoutRun,
			BigDecimal ownPassRate, BigDecimal heldoutPassRate, BigDecimal gapPoints, String gapWarning,
			boolean contaminated, String contaminatedNote, int unseenLeft, FailureCounts failures,
			Integer heldoutOutsideScope) {
	}

	private final JdbcAgentStore store;

	private final AgentService agents;

	private final TutorService tutor;

	private final UsageLedger ledger;

	private final HeldoutPool pool;

	private final Executor executor;

	public AgentRunService(JdbcAgentStore store, AgentService agents, TutorService tutor, UsageLedger ledger,
			HeldoutPool pool, Executor executor) {
		this.store = store;
		this.agents = agents;
		this.tutor = tutor;
		this.ledger = ledger;
		this.pool = pool;
		this.executor = executor;
	}

	// --- estimate and start ---

	private record Plan(List<NewItem> items, HeldoutPool.Draw draw, int runNumber) {
	}

	public Estimate estimate(long agentId, int versionNumber, RunKind kind) {
		Agent a = agents.agent(agentId);
		Version v = agents.version(agentId, versionNumber);
		Plan plan = plan(a, kind);
		return estimate(a, v, kind, plan);
	}

	private Estimate estimate(Agent a, Version v, RunKind kind, Plan plan) {
		TutorService agentTutor = tutor.forAgent(v.settings().profile());
		BigDecimal max = plan.items().stream()
			.map(i -> agentTutor.worstCasePerQuestion(i.questionText()))
			.reduce(BigDecimal.ZERO, BigDecimal::add);
		BigDecimal avg = store.averageCostPerQuestion();
		BigDecimal typical = avg == null ? null
				: avg.multiply(BigDecimal.valueOf(plan.items().size())).setScale(6, RoundingMode.UP);
		BigDecimal cap = ledger.capFor(a.studentId()).orElseThrow(() -> new TutorService.UnknownStudentException(a.studentId()));
		BigDecimal used = ledger.spent(a.studentId()).setScale(6, RoundingMode.HALF_UP);
		BigDecimal remaining = cap.subtract(used).max(BigDecimal.ZERO);
		boolean allowed = used.add(max).compareTo(cap) <= 0;
		String message = allowed
				? "This run asks " + plan.items().size() + " questions and costs at most $" + usd(max) + ". You have $"
						+ usd(remaining) + " left of your $" + usd(cap) + " limit."
				: "This run could cost up to $" + usd(max) + ", and you have $" + usd(remaining) + " left of your $"
						+ usd(cap) + " limit. It will not start. Use fewer tests or fewer passages, or ask your "
						+ "instructor to raise the limit.";
		Integer unseenLeft = kind == RunKind.HELDOUT ? pool.size() - store.seenQuestions(a.id()).size() : null;
		Integer seenInDraw = kind == RunKind.HELDOUT ? plan.draw().seenCount() : null;
		return new Estimate(kind, v.versionNumber(), plan.items().size(), typical, max, used, cap, remaining, allowed,
				message, unseenLeft, seenInDraw);
	}

	/** Starts a run in the background and returns it (RUNNING), or refuses it when it could pass the cost cap. */
	public synchronized RunView start(long agentId, int versionNumber, StartRequest request) {
		if (request == null || request.kind() == null) {
			throw new IllegalArgumentException("kind is required (OWN or HELDOUT)");
		}
		RunKind kind = request.kind();
		Agent a = agents.agent(agentId);
		Version v = agents.version(agentId, versionNumber);
		if (store.runsOf(agentId).stream().anyMatch(r -> r.status() == RunStatus.RUNNING)) {
			throw new ConflictException("This agent already has a run in progress. Wait for it to finish.");
		}
		Plan plan = plan(a, kind);
		Estimate e = estimate(a, v, kind, plan);
		if (!e.allowed()) {
			long refused = store.createRun(v.id(), kind, plan.runNumber(), RunStatus.REFUSED_CAP, e.message(), e.maxUsd(),
					false, 0, List.of());
			throw new CapExceededException(e.message(), refused, e.maxUsd(), e.remainingUsd());
		}
		boolean contaminated = plan.draw() != null && plan.draw().contaminated();
		int seen = plan.draw() == null ? 0 : plan.draw().seenCount();
		long runId = store.createRun(v.id(), kind, plan.runNumber(), RunStatus.RUNNING, null, e.maxUsd(), contaminated,
				seen, plan.items());
		executor.execute(() -> execute(runId));
		return view(runId);
	}

	private Plan plan(Agent a, RunKind kind) {
		int runNumber = store.nextRunNumber(a.id(), kind);
		if (kind == RunKind.OWN) {
			List<TestCase> cases = store.testCases(a.id());
			if (cases.isEmpty()) {
				throw new IllegalArgumentException("Add at least one test case before running your tests.");
			}
			return new Plan(cases.stream()
				.map(c -> new NewItem(CASE_REF + c.id(), null, c.question(), c.expectation(), c.expectedText()))
				.toList(), null, runNumber);
		}
		HeldoutPool.Draw draw = pool.draw(a.id(), runNumber, store.seenQuestions(a.id()));
		return new Plan(draw.questions().stream()
			.map(q -> new NewItem(HELDOUT_REF + q.id(), q.type().name().toLowerCase(Locale.ROOT), q.question(),
					RunScorer.expectation(q), RunScorer.expectedText(q)))
			.toList(), draw, runNumber);
	}

	/** Asks every item in order. Runs in the background in the app and inline in tests. */
	void execute(long runId) {
		Run run = store.run(runId).orElseThrow();
		long agentId = store.agentOfRun(runId).orElseThrow();
		Agent a = agents.agent(agentId);
		Version v = store.version(run.agentVersionId()).orElseThrow();
		TutorService agentTutor = tutor.forAgent(v.settings().profile());
		List<RunItem> items = store.items(runId);
		RunStatus status = RunStatus.DONE;
		String message = null;
		try {
			for (RunItem item : items) {
				TutorResponse r = agentTutor.ask(a.studentId(), item.questionText());
				if ("COST_CAP_REACHED".equals(r.reason())) {
					status = RunStatus.REFUSED_CAP;
					message = "Stopped: the spending limit was reached after " + (item.position() - 1) + " of "
							+ items.size() + " questions.";
					break;
				}
				RunScorer.Verdict verdict = score(item, r);
				store.recordItem(item.id(), new ItemResult(r.answer(), r.status().name(), r.reason(),
						r.citations().stream().map(TutorResponse.Citation::chunkId).toList(), verdict.passed(),
						verdict.note(), r.usage().costUsd(), r.usage().inputTokens(), r.usage().outputTokens(),
						verdict.outOfScope()));
			}
		}
		catch (TutorService.ModelUnavailableException e) {
			status = RunStatus.FAILED;
			message = "The model was unavailable, so the run stopped. Questions already answered are kept.";
			log.warn("agent run {} stopped: {}", runId, e.getMessage());
		}
		catch (RuntimeException e) {
			status = RunStatus.FAILED;
			message = "Something went wrong, so the run stopped. Questions already answered are kept.";
			log.error("agent run {} failed", runId, e);
		}
		finally {
			// Every question of a held-out run was shown to the student, so it is seen from now on.
			if (run.kind() == RunKind.HELDOUT) {
				store.markSeen(agentId, runId, items.stream().map(i -> heldoutId(i.questionRef())).toList());
			}
			store.finishRun(runId, status, message);
		}
	}

	private RunScorer.Verdict score(RunItem item, TutorResponse r) {
		if (item.questionRef().startsWith(HELDOUT_REF)) {
			GoldQuestion q = pool.find(heldoutId(item.questionRef()))
				.orElseThrow(() -> new IllegalStateException("held-out question missing: " + item.questionRef()));
			return RunScorer.scoreHeldout(q, r);
		}
		return RunScorer.scoreOwn(item.expectation(), item.expectedText(), r);
	}

	static int heldoutId(String ref) {
		return Integer.parseInt(ref.substring(HELDOUT_REF.length()));
	}

	// --- reading runs ---

	public List<RunLine> runs(long agentId) {
		agents.agent(agentId);
		return store.runsOf(agentId).stream().map(r -> line(agentId, r)).toList();
	}

	public RunView view(long runId) {
		Run run = store.run(runId).orElseThrow(() -> new NotFoundException("no run " + runId));
		long agentId = store.agentOfRun(runId).orElseThrow();
		boolean hidden = hidesExpected(run);
		return new RunView(line(agentId, run), hidden, store.items(runId).stream().map(i -> view(run, i)).toList());
	}

	/** Expected answers of a held-out run stay on the server until the run is DONE. */
	static boolean hidesExpected(Run run) {
		return run.kind() == RunKind.HELDOUT && run.status() != RunStatus.DONE;
	}

	/**
	 * While a held-out run is not DONE, the question's type, expectation, expected answer and score note are left out:
	 * each of them gives away part of the answer key.
	 */
	static ItemView view(Run run, RunItem i) {
		boolean hide = hidesExpected(run);
		return new ItemView(i.id(), i.position(), i.questionRef(), hide ? null : i.questionType(), i.questionText(),
				hide ? null : i.expectation(), hide ? null : i.expectedText(), i.answerText(), i.status(), i.reason(),
				i.citationChunkIds(), i.passed(), hide ? null : i.scoreNote(), i.failureTag(), i.failureExplanation(),
				i.costUsd(), i.outOfScope());
	}

	RunLine line(long agentId, Run r) {
		int answered = r.status() == RunStatus.RUNNING
				? (int) store.items(r.id()).stream().filter(i -> i.status() != null).count()
				: answeredCount(r);
		return new RunLine(r.id(), agentId, r.versionNumber(), r.kind(), r.runNumber(), r.status(), r.statusMessage(),
				r.startedAt(), r.finishedAt(), r.questionCount(), answered, r.passedCount(), r.needsCheckCount(),
				r.passRate(), r.costUsd(), r.estimatedMaxUsd(), r.contaminated(), r.seenCount(), contaminatedNote(r),
				r.outOfScopeCount());
	}

	private int answeredCount(Run r) {
		return r.status() == RunStatus.DONE ? r.questionCount()
				: (int) store.items(r.id()).stream().filter(i -> i.status() != null).count();
	}

	static String contaminatedNote(Run r) {
		if (!r.contaminated()) {
			return null;
		}
		return r.seenCount() + " of " + r.questionCount() + " questions in this run were already used in an earlier "
				+ "run of this agent. There were not enough unseen questions left, so this score is less trustworthy.";
	}

	// --- failure tags ---

	public ItemView tagFailure(long itemId, FailureRequest r) {
		RunItem item = store.item(itemId).orElseThrow(() -> new NotFoundException("no run item " + itemId));
		Run run = store.run(item.runId()).orElseThrow();
		if (!run.status().finished()) {
			throw new ConflictException("The run is still in progress. Tag failures when it is finished.");
		}
		if (Boolean.TRUE.equals(item.passed())) {
			throw new IllegalArgumentException("This question passed. Only failed or unchecked questions can be tagged.");
		}
		if (r == null) {
			throw new IllegalArgumentException("a request body is required");
		}
		String explanation = r.failureExplanation() == null || r.failureExplanation().isBlank() ? null
				: r.failureExplanation().strip();
		if (explanation != null && explanation.length() > MAX_FAILURE_EXPLANATION) {
			throw new IllegalArgumentException("failureExplanation is longer than " + MAX_FAILURE_EXPLANATION + " characters");
		}
		store.tagFailure(itemId, r.failureTag(), explanation);
		return view(run, store.item(itemId).orElseThrow());
	}

	// --- compare and summary ---

	public Comparison compare(long agentId, long runA, long runB) {
		agents.agent(agentId);
		Run a = ownRun(agentId, runA);
		Run b = ownRun(agentId, runB);
		for (Run r : List.of(a, b)) {
			if (r.status() != RunStatus.DONE) {
				throw new ConflictException("Run " + r.id() + " is not done, so it cannot be compared.");
			}
		}
		Map<String, RunItem> inA = byQuestion(a);
		Map<String, RunItem> inB = byQuestion(b);
		List<String> keys = new ArrayList<>(inA.keySet());
		inB.keySet().stream().filter(k -> !inA.containsKey(k)).forEach(keys::add);
		List<CompareRow> rows = new ArrayList<>();
		int[] t = new int[Change.values().length];
		for (String k : keys) {
			RunItem x = inA.get(k);
			RunItem y = inB.get(k);
			Change c = change(x, y);
			t[c.ordinal()]++;
			rows.add(new CompareRow((x != null ? x : y).questionText(), x == null ? null : x.passed(),
					y == null ? null : y.passed(), c == Change.FIXED || c == Change.BROKE, c));
		}
		String note = a.kind() != b.kind() ? "These runs are of different kinds (your tests and unseen questions), so "
				+ "few or no questions match." : a.kind() == RunKind.HELDOUT ? "Each unseen run draws new questions, "
						+ "so most questions appear in only one of the two runs." : null;
		return new Comparison(line(agentId, a), line(agentId, b), rows,
				new CompareTotals(t[Change.FIXED.ordinal()], t[Change.BROKE.ordinal()],
						t[Change.STILL_PASSING.ordinal()], t[Change.STILL_FAILING.ordinal()],
						t[Change.NEEDS_CHECK.ordinal()], t[Change.ONLY_IN_A.ordinal()], t[Change.ONLY_IN_B.ordinal()]),
				note);
	}

	private Run ownRun(long agentId, long runId) {
		Run r = store.run(runId).orElseThrow(() -> new NotFoundException("no run " + runId));
		if (store.agentOfRun(runId).orElseThrow() != agentId) {
			throw new NotFoundException("run " + runId + " is not a run of agent " + agentId);
		}
		return r;
	}

	/** Own tests are matched by question text (saving tests gives them new ids); held-out ones by question id. */
	private Map<String, RunItem> byQuestion(Run run) {
		Map<String, RunItem> m = new LinkedHashMap<>();
		for (RunItem i : store.items(run.id())) {
			String key = i.questionRef().startsWith(HELDOUT_REF) ? i.questionRef()
					: "q:" + i.questionText().strip().toLowerCase(Locale.ROOT).replaceAll("\\s+", " ");
			m.putIfAbsent(key, i);
		}
		return m;
	}

	static Change change(RunItem a, RunItem b) {
		if (a == null) {
			return Change.ONLY_IN_B;
		}
		if (b == null) {
			return Change.ONLY_IN_A;
		}
		if (a.passed() == null || b.passed() == null) {
			return Change.NEEDS_CHECK;
		}
		if (a.passed() && b.passed()) {
			return Change.STILL_PASSING;
		}
		if (!a.passed() && !b.passed()) {
			return Change.STILL_FAILING;
		}
		return b.passed() ? Change.FIXED : Change.BROKE;
	}

	public Summary summary(long agentId) {
		agents.agent(agentId);
		List<Run> runs = store.runsOf(agentId);
		Optional<Run> own = latestDone(runs, RunKind.OWN);
		Optional<Run> held = latestDone(runs, RunKind.HELDOUT);
		BigDecimal ownRate = own.map(Run::passRate).orElse(null);
		BigDecimal heldRate = held.map(Run::passRate).orElse(null);
		BigDecimal gap = ownRate != null && heldRate != null ? ownRate.subtract(heldRate) : null;
		String warning = gap != null && gap.compareTo(GAP_WARNING_POINTS) > 0
				? "Your own tests score " + gap.stripTrailingZeros().toPlainString() + " points higher than the unseen "
						+ "questions. Your tests may be easier than real questions, or too close to what you tuned for. "
						+ "Look at what failed on the unseen questions and add tests like them."
				: null;
		List<RunItem> latestItems = new ArrayList<>();
		own.ifPresent(r -> latestItems.addAll(store.items(r.id())));
		held.ifPresent(r -> latestItems.addAll(store.items(r.id())));
		return new Summary(agentId, store.versions(agentId).size(), own.map(r -> line(agentId, r)).orElse(null),
				held.map(r -> line(agentId, r)).orElse(null), ownRate, heldRate, gap, warning,
				held.map(Run::contaminated).orElse(false), held.map(AgentRunService::contaminatedNote).orElse(null),
				pool.size() - store.seenQuestions(agentId).size(), failureCounts(latestItems),
				held.map(Run::outOfScopeCount).orElse(null));
	}

	static Optional<Run> latestDone(List<Run> runs, RunKind kind) {
		return runs.stream().filter(r -> r.kind() == kind && r.status() == RunStatus.DONE).reduce((x, y) -> y);
	}

	static FailureCounts failureCounts(List<RunItem> items) {
		List<RunItem> failed = items.stream().filter(RunItem::failed).toList();
		return new FailureCounts(failed.size(), (int) failed.stream().filter(i -> i.failureTag() != null).count(),
				(int) failed.stream().filter(i -> i.failureExplanation() != null && !i.failureExplanation().isBlank()).count());
	}

	static String usd(BigDecimal v) {
		return v.setScale(4, RoundingMode.UP).toPlainString();
	}

}
