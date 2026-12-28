package com.praxis.lab.jobtask;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.math.BigDecimal;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;

import org.junit.jupiter.api.Test;
import org.springframework.http.HttpStatus;
import org.springframework.web.server.ResponseStatusException;

import com.praxis.lab.jobtask.TaskAttempt.CheckRow;
import com.praxis.lab.jobtask.TaskAttempt.CheckStatus;
import com.praxis.lab.jobtask.TaskAttempt.Reflections;
import com.praxis.lab.jobtask.TaskAttemptService.SaveRequest;
import com.praxis.lab.retrieval.CompanyResolver;
import com.praxis.lab.retrieval.QuestionSearch;
import com.praxis.lab.retrieval.RetrievedChunk;
import com.praxis.lab.retrieval.Retriever;
import com.praxis.lab.retrieval.SearchFilter;
import com.praxis.lab.tutor.FakeModelClient;
import com.praxis.lab.tutor.ModelPricing;
import com.praxis.lab.tutor.TutorController;
import com.praxis.lab.tutor.TutorResponse;
import com.praxis.lab.tutor.TutorService;
import com.praxis.lab.tutor.UsageLedger;

/** The whole attempt flow with FakeModelClient: ask, open a citation, fill the worksheet, submit, report. */
class TaskAttemptFlowTest {

	static final long STUDENT = 7;
	static final long OTHER_STUDENT = 8;

	static final class Ledger implements UsageLedger {

		final Map<Long, BigDecimal> caps = new HashMap<>(Map.of(STUDENT, new BigDecimal("1.00"), OTHER_STUDENT,
				new BigDecimal("1.00")));
		final List<String> actions = new ArrayList<>();

		@Override
		public Optional<BigDecimal> capFor(long studentId) {
			return Optional.ofNullable(caps.get(studentId));
		}

		@Override
		public BigDecimal spent(long studentId) {
			return BigDecimal.ZERO;
		}

		@Override
		public void log(long studentId, String action, int tokens, BigDecimal cost) {
			actions.add(studentId + ":" + action);
		}

		@Override
		public long demoStudentId() {
			return STUDENT;
		}

		@Override
		public Optional<Long> seededStudentId(String email) {
			return Optional.empty();
		}

	}

	static final long INCOME = 501;
	static final long RISKS = 502;

	static RetrievedChunk chunk(long id, String section, String text) {
		return new RetrievedChunk(id, 3, 3, "Microsoft Corporation", "Microsoft 10-K", section,
				"Microsoft Corporation | 10-K | FY ended 2026-06-30 | " + section, null, (int) id, 0.5, text, "all");
	}

	static final Retriever RETRIEVER = new Retriever() {
		@Override
		public List<RetrievedChunk> search(String query, int limit, SearchFilter filter) {
			return List.of(
					chunk(INCOME, "Item 8 Financial Statements",
							"Table: INCOME STATEMENTS\n(In millions, except per share amounts)\nTotal revenue | 2026 | 331,839\n"
									+ "Total revenue | 2025 | 281,724\nOperating income | 2026 | 155,237"),
					chunk(RISKS, "Item 1A Risk Factors", "Cyber incidents and attacks could adversely affect our business."));
		}
	};

	final Ledger ledger = new Ledger();
	final MemoryTaskAttemptStore store = new MemoryTaskAttemptStore();
	final JobTaskCatalog catalog = JobTaskCatalog.load(Path.of("config/job-tasks.yml"));
	final TaskAttemptService attempts = new TaskAttemptService(catalog, store, ledger);
	final FakeModelClient model = FakeModelClient
		.replying("Microsoft's total revenue was $331,839 million in fiscal 2026 [1].");
	final TutorService tutor = new TutorService(
			new QuestionSearch(RETRIEVER, CompanyResolver.load(Path.of("config/companies.yml"))), model, ledger,
			new ModelPricing(new BigDecimal("0.15"), new BigDecimal("0.65")), 800, 6);
	final TutorController tutorController = new TutorController(tutor, attempts);
	final JobTaskController controller = new JobTaskController(catalog, attempts);

	static final String Q = "What was Microsoft's total revenue in fiscal 2026?";

	private long attemptWithOneAnswer() {
		long id = controller.start("T1", null).id();
		tutorController.ask(new TutorController.AskRequest(null, Q, id));
		return id;
	}

	private static CheckRow row(String checkId, String value, CheckStatus status) {
		return new CheckRow(checkId, "", value, status, "");
	}

	@Test
	void studentsSeeTheBriefAndCheckLabelsButNotTheAnswers() {
		assertThat(controller.tasks()).extracting(JobTaskController.TaskCard::id).containsExactly("T1", "T2", "T3", "T4");
		JobTaskController.TaskDetail t1 = controller.task("T1");
		assertThat(t1.checks()).extracting(JobTaskController.CheckLabel::label).contains("Total revenue, fiscal 2026");
		assertThat(t1.toString()).doesNotContain("331,839").doesNotContain("chunk 17127").doesNotContain("June 30, 2026 (cover");
	}

	@Test
	void anAskWithTaskAttemptIdIsLinkedAndAskedAsTheAttemptsStudent() {
		long id = attemptWithOneAnswer();

		TaskAttemptService.AttemptView view = controller.attempt(id);
		assertThat(view.questions()).singleElement().satisfies(q -> {
			assertThat(q.question()).isEqualTo(Q);
			assertThat(q.response().status()).isEqualTo(TutorResponse.Status.ANSWERED);
			assertThat(q.response().citations()).extracting(TutorResponse.Citation::chunkId).containsExactly(INCOME);
		});
		assertThat(ledger.actions).containsExactly(STUDENT + ":tutor.ask.answered");
		assertThat(model.calls).hasSize(1);
	}

	@Test
	void anAskWithoutTaskAttemptIdIsNotLinked() {
		long id = controller.start("T1", null).id();
		tutorController.ask(new TutorController.AskRequest(null, Q, null));
		assertThat(controller.attempt(id).questions()).isEmpty();
	}

	@Test
	void anAskForAnotherStudentsOrAMissingOrASubmittedAttemptIsRefusedBeforeTheModel() {
		long id = attemptWithOneAnswer();
		assertThatThrownBy(() -> tutorController.ask(new TutorController.AskRequest(OTHER_STUDENT, Q, id)))
			.isInstanceOfSatisfying(ResponseStatusException.class,
					e -> assertThat(e.getStatusCode()).isEqualTo(HttpStatus.BAD_REQUEST));
		assertThatThrownBy(() -> tutorController.ask(new TutorController.AskRequest(null, Q, 999L)))
			.isInstanceOfSatisfying(ResponseStatusException.class,
					e -> assertThat(e.getStatusCode()).isEqualTo(HttpStatus.NOT_FOUND));
		controller.submit(id);
		assertThatThrownBy(() -> tutorController.ask(new TutorController.AskRequest(null, Q, id)))
			.isInstanceOfSatisfying(ResponseStatusException.class,
					e -> assertThat(e.getStatusCode()).isEqualTo(HttpStatus.CONFLICT));
		assertThat(model.calls).hasSize(1);
	}

	@Test
	void onlyCitationsShownInTheAttemptCanBeLoggedAsOpened() {
		long id = attemptWithOneAnswer();
		controller.event(id, new JobTaskController.CitationOpened(INCOME));
		assertThat(store.events(id)).extracting(TaskAttempt.Event::chunkId).containsExactly(INCOME);
		// Chunk 502 was retrieved but not cited, so the student never saw it.
		assertThatThrownBy(() -> controller.event(id, new JobTaskController.CitationOpened(RISKS)))
			.isInstanceOf(IllegalArgumentException.class);
		assertThatThrownBy(() -> controller.event(id, new JobTaskController.CitationOpened(null)))
			.isInstanceOf(IllegalArgumentException.class);
	}

	@Test
	void reportFlagsVerifiedRowsThatWereNotCheckedOrDoNotMatch() {
		long id = attemptWithOneAnswer();
		controller.event(id, new JobTaskController.CitationOpened(INCOME));
		attempts.save(id, new SaveRequest("Microsoft, fiscal year ended June 30, 2026: revenue $331.8 billion.", List.of(
				row("T1-C1", "$331,839 million", CheckStatus.VERIFIED), // opened and right
				row("T1-C3", "155,237", CheckStatus.VERIFIED), // opened and right
				row("T1-C5", "$133,749 million", CheckStatus.VERIFIED), // right, but no opened passage holds it
				row("T1-C2", "$281,000 million", CheckStatus.VERIFIED), // wrong, and not in the opened passage
				row("T1-C7", "$18.00", CheckStatus.NOT_VERIFIED), // not verified: no flags
				row("T1-C4", "$128,528 million", CheckStatus.MISTAKE_FOUND)), Reflections.EMPTY));

		TaskReport r = controller.report(id);

		assertThat(r.checks()).extracting(TaskReport.CheckLine::flags).containsExactly(List.of(), List.of(),
				List.of(TaskReport.SOURCE_NOT_OPENED), List.of(TaskReport.SOURCE_NOT_OPENED, TaskReport.VALUE_MISMATCH),
				List.of(), List.of());
		assertThat(r.checks().get(0).expected()).isEqualTo("$331,839 million");
		assertThat(r.checks().get(0).sourceNote()).contains("chunk 17127");
		assertThat(r.checks().get(0).label()).isEqualTo("Total revenue, fiscal 2026");
		assertThat(r.flags()).filteredOn(f -> f.severity() == TaskReport.Severity.FLAG)
			.extracting(TaskReport.Flag::checkPosition).containsExactly(3, 4, 4);
		assertThat(r.questions()).singleElement()
			.satisfies(q -> assertThat(q.citations()).singleElement().extracting(TaskReport.CitationLine::opened).isEqualTo(true));
		assertThat(r.citationsOpened()).singleElement().satisfies(o -> {
			assertThat(o.chunkId()).isEqualTo(INCOME);
			assertThat(o.contextHeader()).contains("Item 8 Financial Statements");
		});
		assertThat(r.checksNotAddressed()).containsExactly("Net income, fiscal 2025", "Diluted EPS, fiscal 2025",
				"Three biggest risks");
	}

	@Test
	void verifiedWithNothingOpenedIsFlaggedEvenForAFact() {
		long id = attemptWithOneAnswer();
		attempts.save(id, new SaveRequest("", List.of(row("T1-C9", "competition, cyber attacks, regulation",
				CheckStatus.VERIFIED)), Reflections.EMPTY));
		assertThat(controller.report(id).checks().get(0).flags()).containsExactly(TaskReport.SOURCE_NOT_OPENED);
	}

	@Test
	void trapsNotMentionedAreHintsOnly() {
		long id = attemptWithOneAnswer();
		attempts.save(id, new SaveRequest("Revenue for the fiscal year ended June 30, 2026 was $331,839 million.",
				List.of(new CheckRow(null, "EPS", "$17.95", CheckStatus.NOT_VERIFIED, "Used diluted, not basic.")),
				new Reflections("", "", "")));

		TaskReport r = controller.report(id);

		assertThat(r.traps()).extracting(TaskReport.TrapLine::mentioned).containsExactly(true, true, false);
		assertThat(r.flags()).singleElement().satisfies(f -> {
			assertThat(f.severity()).isEqualTo(TaskReport.Severity.HINT);
			assertThat(f.message()).startsWith(TaskReport.TRAP_NOT_MENTIONED).contains("keyword check only");
		});
		// An "Other" row has no expected value.
		assertThat(r.checks().get(0).expected()).isNull();
	}

	@Test
	void theWorksheetIsValidated() {
		long id = controller.start("T2", null).id();
		String max = "x".repeat(1500);
		attempts.save(id, new SaveRequest("a", List.of(), new Reflections(max, max, max)));
		assertThat(controller.attempt(id).reflections().nextTime()).hasSize(1500);

		assertThatThrownBy(() -> attempts.save(id, new SaveRequest("a", List.of(), new Reflections(max + "x", "", ""))))
			.hasMessageContaining("longer than 1,500");
		assertThatThrownBy(() -> attempts.save(id, new SaveRequest("a", List.of(row(null, "1", null)), null)))
			.hasMessageContaining("status is required");
		assertThatThrownBy(() -> attempts.save(id, new SaveRequest("a", List.of(row("T1-C1", "1", CheckStatus.VERIFIED)), null)))
			.hasMessageContaining("not a check of T2");
		List<CheckRow> many = java.util.Collections.nCopies(41, row(null, "1", CheckStatus.NOT_VERIFIED));
		assertThatThrownBy(() -> attempts.save(id, new SaveRequest("a", many, null))).hasMessageContaining("at most 40");
	}

	@Test
	void submitGivesASummaryAndLocksTheAttempt() {
		long id = attemptWithOneAnswer();
		controller.event(id, new JobTaskController.CitationOpened(INCOME));
		controller.event(id, new JobTaskController.CitationOpened(INCOME));
		attempts.save(id, new SaveRequest("Revenue rose to $331,839 million.", List.of(
				row("T1-C1", "$331,839 million", CheckStatus.VERIFIED),
				row("T1-C2", "?", CheckStatus.NOT_VERIFIED),
				row("T1-C3", "1", CheckStatus.MISTAKE_FOUND)), new Reflections("It found the table.", "", "Open sources.")));

		TaskAttemptService.Summary s = controller.submit(id);

		assertThat(s.status()).isEqualTo(TaskAttempt.Status.SUBMITTED);
		assertThat(s.submittedAt()).isNotNull();
		assertThat(s.questionsAsked()).isEqualTo(1);
		assertThat(s.citationsOpened()).isEqualTo(1);
		assertThat(List.of(s.checks(), s.verified(), s.notVerified(), s.mistakesFound())).containsExactly(3, 1, 1, 1);
		assertThat(s.reflectionsFilled()).isEqualTo(2);
		assertThat(s.answerWords()).isEqualTo(5);
		// Submitting again returns the same summary; changes are refused.
		assertThat(controller.submit(id).submittedAt()).isEqualTo(s.submittedAt());
		assertThatThrownBy(() -> attempts.save(id, new SaveRequest("", List.of(), null)))
			.isInstanceOf(TaskAttemptService.SubmittedException.class);
		assertThatThrownBy(() -> controller.event(id, new JobTaskController.CitationOpened(INCOME)))
			.isInstanceOf(TaskAttemptService.SubmittedException.class);
		// The report is still available.
		assertThat(controller.report(id).status()).isEqualTo(TaskAttempt.Status.SUBMITTED);
	}

	@Test
	void unknownTaskOrStudentIsNotFound() {
		assertThatThrownBy(() -> controller.start("T9", null)).isInstanceOf(TaskAttemptService.NotFoundException.class);
		assertThatThrownBy(() -> controller.start("T1", new JobTaskController.NewAttempt(99L)))
			.isInstanceOf(TaskAttemptService.NotFoundException.class);
		assertThatThrownBy(() -> controller.attempt(42)).isInstanceOf(TaskAttemptService.NotFoundException.class);
		assertThat(JobTaskController.teaser("Hi, I need a sheet. Please give me more.")).isEqualTo("Hi, I need a sheet.");
	}

}
