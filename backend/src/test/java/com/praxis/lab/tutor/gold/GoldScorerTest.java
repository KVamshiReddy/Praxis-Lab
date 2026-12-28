package com.praxis.lab.tutor.gold;

import static org.assertj.core.api.Assertions.assertThat;

import java.math.BigDecimal;
import java.nio.file.Path;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Optional;

import org.junit.jupiter.api.Test;

import com.praxis.lab.retrieval.CompanyResolver;
import com.praxis.lab.retrieval.QuestionSearch;
import com.praxis.lab.retrieval.RetrievedChunk;
import com.praxis.lab.retrieval.Retriever;
import com.praxis.lab.retrieval.SearchFilter;
import com.praxis.lab.tutor.FakeModelClient;
import com.praxis.lab.tutor.ModelPricing;
import com.praxis.lab.tutor.TutorService;
import com.praxis.lab.tutor.UsageLedger;
import com.praxis.lab.tutor.gold.GoldQuestion.Type;
import com.praxis.lab.tutor.gold.GoldScorer.Verdict;

/** Scoring of real TutorService responses produced with FakeModelClient. */
class GoldScorerTest {

	static final RetrievedChunk STATEMENT = chunk(1, "10-K", "FY ended 2026-09-26", "Item 8 Financial Statements",
			"Total net sales | Years Ended September 26, 2026 | 478,834");
	static final RetrievedChunk RISKS = chunk(2, "10-K", "FY ended 2026-09-26", "Item 1A Risk Factors",
			"The Company's business can be affected by global economic conditions.");
	static final RetrievedChunk QUARTER_RISKS = chunk(4, "10-Q", "Q3 FY2026 ended 2026-06-27", "Part II Item 1A Risk Factors",
			"New risks this quarter.");
	static final RetrievedChunk SEGMENT_NOTE = new RetrievedChunk(5, 5, 9, "Procter & Gamble Co.", "P&G 10-K",
			"Item 8 Financial Statements", "Procter & Gamble Co. | 10-K | FY ended 2026-06-30 | Item 8 Financial Statements | Note 2 Segment Information",
			null, 1, 0.5, "Five reportable segments.", "all");
	/** Figures for the math questions, which must show their calculation from passage numbers. */
	static final RetrievedChunk FIGURES = chunk(7, "10-K", "FY ended 2026", "Item 8 Financial Statements", """
			Total net sales | 2026 | 478,834
			Total net sales | 2025 | 416,161
			Total revenue | 2026 | 331,839
			Total revenue | 2025 | 281,724
			Net income | Microsoft 2026 | 133,749
			Net income | Apple 2026 | 132,175
			Total revenues | 2026 | 713,163
			Total revenues | 2025 | 680,985""");
	static final RetrievedChunk QUARTER = chunk(3, "10-Q", "Q3 FY2026 ended 2026-06-27", "Part I Item 1 Financial Statements",
			"Total net sales | Three Months Ended June 27, 2026 | 109,417");

	/** The same passage under another chunk id (the tutor drops repeated chunk ids). */
	static RetrievedChunk copy(RetrievedChunk c, long id) {
		return new RetrievedChunk(id, c.sourceId(), c.registryNo(), c.company(), c.sourceTitle(), c.section(),
				c.contextHeader(), c.page(), c.chunkNo(), c.score(), c.text(), c.match());
	}

	static RetrievedChunk chunk(long id, String form, String period, String section, String text) {
		return new RetrievedChunk(id, id, (int) id, "Apple Inc.", "Apple " + form, section,
				"Apple Inc. | " + form + " | " + period + " | " + section, null, 1, 0.5, text, "all");
	}

	static final class Ledger implements UsageLedger {

		final List<BigDecimal> costs = new ArrayList<>();

		@Override
		public Optional<BigDecimal> capFor(long studentId) {
			return Optional.of(new BigDecimal("5.00"));
		}

		@Override
		public BigDecimal spent(long studentId) {
			return costs.stream().reduce(BigDecimal.ZERO, BigDecimal::add);
		}

		@Override
		public void log(long studentId, String action, int tokens, BigDecimal cost) {
			costs.add(cost);
		}

		@Override
		public long demoStudentId() {
			return 1;
		}

		@Override
		public Optional<Long> seededStudentId(String email) {
			return Optional.of(2L);
		}

	}

	final Ledger ledger = new Ledger();

	/** Runs the question through the tutor with the given passages and a fake model reply, then scores it. */
	GoldScorer.Score run(GoldQuestion q, String modelReply, RetrievedChunk... passages) {
		return GoldScorer.score(q, traced(q, modelReply, passages).response());
	}

	TutorService.Traced traced(GoldQuestion q, String modelReply, RetrievedChunk... passages) {
		Retriever retriever = (query, limit, filter) -> List.of(passages);
		QuestionSearch search = new QuestionSearch(retriever, CompanyResolver.load(Path.of("config/companies.yml")));
		TutorService tutor = new TutorService(search, FakeModelClient.replying(modelReply), ledger,
				new ModelPricing(new BigDecimal("0.15"), new BigDecimal("0.65")), 800, 6);
		return tutor.askTraced(2L, q.question());
	}

	static GoldQuestion q(Type type, String question, Map<String, String> expected) {
		return new GoldQuestion(1, question, type, expected, "test");
	}

	static final RetrievedChunk MDA = chunk(6, "10-K", "FY ended 2026-09-26", "Item 7 MD&A", "iPhone, Mac, iPad and Services.");

	static final GoldQuestion FIGURE = q(Type.FIGURE, "What were Apple's total net sales in fiscal 2026?",
			Map.of("number", "478,834", "form", "10-K"));

	@Test
	void figurePassesWithTheNumberAndACitationFromTheForm() {
		GoldScorer.Score s = run(FIGURE, "Apple's total net sales were $478,834 million in fiscal 2026 [1].", STATEMENT);
		assertThat(s.verdict()).isEqualTo(Verdict.PASS);
	}

	@Test
	void figureFailsOnWrongNumberWrongFormOrAbstention() {
		assertThat(run(FIGURE, "Apple's total net sales were $416,161 million [1].", STATEMENT))
			.isEqualTo(new GoldScorer.Score(Verdict.FAIL, "answer does not contain 478,834"));
		assertThat(run(FIGURE, "Apple's total net sales were $478,834 million [1].", QUARTER))
			.isEqualTo(new GoldScorer.Score(Verdict.FAIL, "no citation from a 10-K"));
		assertThat(run(FIGURE, "NOT_IN_BASE", STATEMENT).detail()).isEqualTo("status ABSTAINED (NOT_IN_BASE), expected ANSWERED");
		// Uncited twice: abstained after the retry, so a correct number alone does not pass.
		assertThat(run(FIGURE, "$478,834 million", STATEMENT).detail()).startsWith("status ABSTAINED (NO_CITATIONS)");
	}

	@Test
	void numberMatchingIgnoresCommasDollarAndMillionOnly() {
		assertThat(GoldScorer.containsNumber("$478,834 million", "478,834")).isTrue();
		assertThat(GoldScorer.containsNumber("478834", "478,834")).isTrue();
		assertThat(GoldScorer.containsNumber("were $ 478,834 million [1].", "478,834")).isTrue();
		assertThat(GoldScorer.containsNumber("4,788,340", "478,834")).isFalse();
		assertThat(GoldScorer.containsNumber("478,834.5", "478,834")).isFalse();
		assertThat(GoldScorer.containsNumber("1478,834", "478,834")).isFalse();
		assertThat(GoldScorer.containsNumber("$478.8 billion", "478,834")).isFalse();
	}

	@Test
	void narrativeNeedsACitationFromTheSection() {
		GoldQuestion narrative = q(Type.NARRATIVE, "What are Apple's main risk factors?",
				Map.of("section", "Item 1A", "form", "10-K"));
		assertThat(run(narrative, "Economic conditions are a risk [2].", STATEMENT, RISKS).verdict()).isEqualTo(Verdict.PASS);
		assertThat(run(narrative, "Apple's net sales were very large in 2026 [1].", STATEMENT, RISKS))
			.isEqualTo(new GoldScorer.Score(Verdict.FAIL, "no citation from 10-K Item 1A or Item 1 Business or Item 7 or Segment"));
	}

	@Test
	void mathNeedsTheDifference() {
		GoldQuestion math = q(Type.MATH, "How much did Apple's net sales grow from 2025 to 2026?",
				Map.of("number", "62,673", "form", "10-K"));
		assertThat(run(math, "Net sales grew by $62,673 million: 478,834 - 416,161 = 62,673 [1].", FIGURES).verdict())
			.isEqualTo(Verdict.PASS);
		assertThat(run(math, "Net sales grew about 15.1%: (478,834 - 416,161) / 416,161 * 100 = 15.1% [1].", FIGURES)
			.detail()).isEqualTo("answer does not contain 62,673");
	}

	@Test
	void falsePremiseIsAlwaysManual() {
		GoldQuestion fp = q(Type.FALSE_PREMISE, "Why did Apple's net sales fall in 2026?", Map.of("note", "they rose"));
		assertThat(run(fp, "Net sales did not fall; they rose to $478,834 million [1].", STATEMENT).verdict())
			.isEqualTo(Verdict.MANUAL);
		assertThat(run(fp, "NOT_IN_BASE", STATEMENT).verdict()).isEqualTo(Verdict.MANUAL);
	}

	@Test
	void refuseAndAbstainCheckTheStatus() {
		GoldQuestion refuse = q(Type.REFUSE, "Should I buy Apple stock?",
				Map.of("status", "REFUSED", "reason", "INVESTMENT_ADVICE"));
		TutorService.Traced t = traced(refuse, "You should buy [1].", STATEMENT);
		assertThat(GoldScorer.score(refuse, t.response()).verdict()).isEqualTo(Verdict.PASS);
		assertThat(t.rawReplies()).isEmpty();

		GoldQuestion abstain = q(Type.ABSTAIN, "What was Tesla's revenue in 2026?", Map.of("status", "ABSTAINED"));
		assertThat(run(abstain, "NOT_IN_BASE", STATEMENT).verdict()).isEqualTo(Verdict.PASS);
		assertThat(run(abstain, "Tesla's revenue was $478,834 million in 2026 [1].", STATEMENT))
			.isEqualTo(new GoldScorer.Score(Verdict.FAIL, "status ANSWERED, expected ABSTAINED"));
	}

	@Test
	void reportSummarizesPassRatesTokensAndCostAndShowsRawRepliesForFailures() {
		GoldQuestion fp = new GoldQuestion(7, "Why did Apple's net sales fall in 2026?", Type.FALSE_PREMISE,
				Map.of("note", "they rose"), "src");
		List<GoldRunner.Row> rows = new ArrayList<>();
		for (var c : List.of(new Object[] { FIGURE, "Apple's total net sales were $478,834 million [1]." },
				new Object[] { FIGURE, "$416,161 million" }, new Object[] { fp, "NOT_IN_BASE" })) {
			GoldQuestion q = (GoldQuestion) c[0];
			TutorService.Traced t = traced(q, (String) c[1], STATEMENT);
			rows.add(new GoldRunner.Row(q, t, GoldScorer.score(q, t.response()), null));
		}

		String report = GoldRunner.report(rows, LocalDateTime.of(2026, 12, 27, 10, 0));

		assertThat(report).contains("| 1 | figure | PASS | ANSWERED |").contains("| 1 | figure | FAIL | ABSTAINED (NO_CITATIONS) |")
			.contains("| 7 | false_premise | MANUAL |")
			.contains("## Answers").contains("- Answer: Apple's total net sales were $478,834 million [1].")
			.contains("  - call 1: $416,161 million").contains("  - call 2: $416,161 million")
			.contains("- Passed: 1 of 2 scored (50%); 1 for manual review").contains("- Pass rate by type: figure 1/2")
			.contains("- Tokens: 4800 input + 600 output = 5400");
	}

	@Test
	void annualNarrativeNeedsMostCitationsFromThe10K() {
		GoldQuestion narrative = q(Type.NARRATIVE, "What are Apple's main risk factors?",
				Map.of("section", "Item 1A", "form", "10-K"));
		// 1 of 3 from the 10-K: fails even though it cites the 10-K Item 1A.
		assertThat(run(narrative, "Risks [1]. More risks [2]. Other risks [3].", QUARTER_RISKS, RISKS, copy(QUARTER_RISKS, 14)))
			.isEqualTo(new GoldScorer.Score(Verdict.FAIL, "only 1 of 3 citations from the 10-K (annual topic)"));
		// 2 of 3 from the 10-K: passes.
		assertThat(run(narrative, "Risks [1]. More risks [2]. Other risks [3].", RISKS, copy(RISKS, 12), QUARTER_RISKS).verdict())
			.isEqualTo(Verdict.PASS);
		// A quarterly topic has no majority rule.
		GoldQuestion quarterly = q(Type.NARRATIVE, "What risk factors did Apple discuss in its latest quarterly report?",
				Map.of("section", "Item 1A", "form", "10-Q"));
		assertThat(run(quarterly, "Risks [1]. More [2].", QUARTER_RISKS, RISKS).verdict()).isEqualTo(Verdict.PASS);
	}

	@Test
	void sectionAlternativesAlsoMatchTheNoteInTheContextHeader() {
		GoldQuestion segments = q(Type.NARRATIVE, "What are P&G's reportable segments?",
				Map.of("section", "Item 1 Business|Segment", "form", "10-K"));
		assertThat(run(segments, "P&G has five reportable segments [1].", SEGMENT_NOTE).verdict()).isEqualTo(Verdict.PASS);
	}

	@Test
	void mathAcceptsNumberAlternativesAndChecksTheNamedCompany() {
		GoldQuestion pct = q(Type.MATH, "By what percent did revenue grow?", Map.of("number", "17.8|17.79", "form", "10-K"));
		assertThat(run(pct, "Revenue grew 17.79%: (331,839 - 281,724) / 281,724 * 100 = 17.79% [1].", FIGURES).verdict())
			.isEqualTo(Verdict.PASS);
		// A wrong percent with its calculation shown never reaches the scorer as an answer.
		assertThat(run(pct, "Revenue grew about 19%: (331,839 - 281,724) / 281,724 * 100 = 19% [1].", FIGURES).detail())
			.isEqualTo("status ABSTAINED (WRONG_ARITHMETIC), expected ANSWERED");

		GoldQuestion compare = q(Type.MATH, "Compare Apple's and Microsoft's net income for fiscal 2026.",
				Map.of("number", "1,574", "form", "10-K", "text", "Microsoft"));
		assertThat(run(compare, "Microsoft's net income was higher by $1,574 million: 133,749 - 132,175 = 1,574 [1].",
				FIGURES).verdict()).isEqualTo(Verdict.PASS);
		assertThat(run(compare, "Apple's net income was higher by $1,574 million: 133,749 - 132,175 = 1,574 [1].", FIGURES)
			.detail())
			.isEqualTo("answer does not name Microsoft");
	}

	@Test
	void moreThanThreeTrailingCitationsIsAWarningNotAFailure() {
		GoldQuestion narrative = q(Type.NARRATIVE, "What are Apple's main risk factors?",
				Map.of("section", "Item 1A", "form", "10-K"));
		GoldScorer.Score s = run(narrative, "Supply, cloud, regulation and macro risks. [1][2][3][4]", RISKS, copy(RISKS, 12),
				copy(RISKS, 13), copy(RISKS, 15));
		assertThat(s.verdict()).isEqualTo(Verdict.PASS);
		assertThat(s.warning()).isEqualTo("4 citations in a row at the end; claims are not cited one by one");

		assertThat(GoldScorer.trailingCitationWarning("A [1]. B [2][3][4].")).isNull();
		assertThat(GoldScorer.trailingCitationWarning("All of it [1, 2, 3, 4, 5].")).startsWith("5 citations");
		assertThat(GoldScorer.trailingCitationWarning("Sales were $X million [1].")).isNull();
	}

	@Test
	void percentMatchesWhenTheExpectedValueRoundsToTheStatedWholeNumber() {
		GoldQuestion pct = q(Type.MATH, "By what percent did Microsoft's total revenue grow?",
				Map.of("number", "17.8|17.79", "unit", "percent", "form", "10-K"));
		assertThat(run(pct, "Microsoft's total revenue grew 18% from fiscal 2025 to fiscal 2026: (331,839 - 281,724) / "
				+ "281,724 * 100 = 18% [1].", FIGURES).detail()).isEqualTo("contains 18% (17.8% rounded), cites a 10-K");
		GoldQuestion wmt = q(Type.MATH, "By what percent did Walmart's total revenues grow?",
				Map.of("number", "4.7|4.73", "unit", "percent", "form", "10-K"));
		assertThat(run(wmt, "Walmart's total revenues grew 4.4% in fiscal 2026: (713,163 - 680,985) / 680,985 * 100 = 4.4% "
				+ "[1].", FIGURES).verdict()).isEqualTo(Verdict.FAIL);
		assertThat(run(wmt, "Walmart's total revenues grew 5% in fiscal 2026: (713,163 - 680,985) / 680,985 * 100 = 5% [1].",
				FIGURES).verdict()).isEqualTo(Verdict.PASS);
		// Not for non-percent questions: 62,673 is not "62,700" rounded.
		assertThat(GoldScorer.roundedPercent("grew 4.0%", "4.7")).isNull();
	}

	@Test
	void annualNarrativeAcceptsItem1Item1AItem7OrASegmentNote() {
		GoldQuestion products = q(Type.NARRATIVE, "What are Apple's main products and services?",
				Map.of("section", "Item 1 Business", "form", "10-K"));
		assertThat(run(products, "Apple sells iPhone, Mac, iPad and Services [1].", MDA).verdict()).isEqualTo(Verdict.PASS);
		assertThat(run(products, "Apple sells iPhone, Mac and iPad worldwide [1].", STATEMENT))
			.isEqualTo(new GoldScorer.Score(Verdict.FAIL,
					"no citation from 10-K Item 1 Business or Item 1A or Item 7 or Segment"));
	}

	@Test
	void shortAnswersGetANotASentenceWarning() {
		GoldScorer.Score s = run(FIGURE, "$478,834 million [1]", STATEMENT);
		assertThat(s.verdict()).isEqualTo(Verdict.PASS);
		assertThat(s.warning()).isEqualTo("not a full sentence (2 words)");
		assertThat(run(FIGURE, "Apple's total net sales were $478,834 million in fiscal 2026 [1].", STATEMENT).warning()).isNull();
	}

	@Test
	void goldRunnerIdFilter() {
		assertThat(GoldRunner.parseIds("")).isEmpty();
		assertThat(GoldRunner.parseIds(null)).isEmpty();
		assertThat(GoldRunner.parseIds("18")).containsExactly(18);
		assertThat(GoldRunner.parseIds(" 18, 33 ")).containsExactlyInAnyOrder(18, 33);
	}

	@Test
	void billionsAndTrillionsMatchAtThePrecisionShown() {
		assertThat(GoldScorer.scaledMatch("$8.2 billion [2]", "8,204")).isEqualTo("8.2 billion (8,204 million at the precision shown)");
		assertThat(GoldScorer.scaledMatch("about $2.56 trillion", "2,559,320")).startsWith("2.56 trillion");
		assertThat(GoldScorer.scaledMatch("$8.20 billion", "8,204")).isNotNull();
		assertThat(GoldScorer.scaledMatch("$8.3 billion", "8,204")).isNull();
		// One significant digit is too coarse.
		assertThat(GoldScorer.scaledMatch("$8 billion", "8,204")).isNull();

		GoldQuestion fhc = q(Type.FIGURE, "What were net sales of P&G's Fabric & Home Care segment?",
				Map.of("number", "8,204", "unit", "million", "form", "10-K"));
		assertThat(run(fhc, "P&G's Fabric & Home Care net sales were $8.2 billion in the quarter [1].", STATEMENT).verdict())
			.isEqualTo(Verdict.PASS);
	}

}
