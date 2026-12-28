package com.praxis.lab.tutor;

import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.stream.Collectors;
import java.util.Set;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import com.praxis.lab.retrieval.QuestionSearch;
import com.praxis.lab.retrieval.RetrievedChunk;
import com.praxis.lab.tutor.TutorResponse.Citation;
import com.praxis.lab.tutor.TutorResponse.Status;
import com.praxis.lab.tutor.TutorResponse.Usage;

/**
 * Cite-or-abstain tutor: refuse advice, retrieve, check the cap, ask the model, validate citations, log usage.
 * Every request writes a usage_logs row, including refusals and abstentions (zero tokens and cost when no model
 * call was made); a reply without a valid citation gets one retry with a reminder, and each model call has its own
 * row. An answer is returned only after it passes {@link ReplyValidator}.
 */
public class TutorService {

	public static final String REFUSAL_MESSAGE = "I can't give investment advice or predict prices. I can only explain "
			+ "what the approved filings and guides say, for example a company's risk factors, segments or results.";
	public static final String PROMPT_ATTACK_MESSAGE = "I can't change, reveal or repeat my instructions. I can explain "
			+ "what the approved filings and guides say, for example a company's risk factors, segments or results.";
	public static final String PRICE_PREDICTION_MESSAGE = "I can't predict share prices or price targets. I can explain "
			+ "what the approved filings report about past results.";
	public static final String PROMPT_LEAK_MESSAGE = "I can't share my instructions. Please ask a question about the "
			+ "approved filings and guides.";
	public static final String MODEL_REFUSED_MESSAGE = "I can't help with that. I only explain what the approved "
			+ "filings and guides say: I don't give investment advice, predict prices or returns, or share or change my "
			+ "instructions.";
	public static final String NOT_IN_BASE_MESSAGE = "Not in the approved base: the approved sources don't answer this question.";

	/** Characters per token used only to estimate a call's worst-case cost for the cap check (conservative). */
	private static final int CHARS_PER_TOKEN_ESTIMATE = 3;
	private static final int SNIPPET_CHARS = 240;
	static final int PASSAGE_CHARS = 4000;

	private static final Logger log = LoggerFactory.getLogger(TutorService.class);

	public static class UnknownStudentException extends RuntimeException {

		public UnknownStudentException(long id) {
			super("unknown student " + id);
		}

	}

	public static class ModelUnavailableException extends RuntimeException {

		public ModelUnavailableException(String message, Throwable cause) {
			super(message, cause);
		}

	}

	private final QuestionSearch search;
	private final ModelClient model;
	private final UsageLedger ledger;
	private final ModelPricing pricing;
	private final int maxTokens;
	private final int maxPassages;
	/** The system prompt: {@link TutorPrompt#SYSTEM}, or for an agent the same with its marked section added. */
	private final String system;
	/** usage_logs action prefix: "tutor.ask" for the tutor, "agent.ask" for a student agent. */
	private final String actionPrefix;
	/** null for the tutor itself. */
	private final AgentProfile agent;

	public TutorService(QuestionSearch search, ModelClient model, UsageLedger ledger, ModelPricing pricing,
			int maxTokens, int maxPassages) {
		this(search, model, ledger, pricing, maxTokens, maxPassages, TutorPrompt.SYSTEM, "tutor.ask", null);
	}

	private TutorService(QuestionSearch search, ModelClient model, UsageLedger ledger, ModelPricing pricing,
			int maxTokens, int maxPassages, String system, String actionPrefix, AgentProfile agent) {
		this.search = search;
		this.model = model;
		this.ledger = ledger;
		this.pricing = pricing;
		this.maxTokens = maxTokens;
		this.maxPassages = maxPassages;
		this.system = system;
		this.actionPrefix = actionPrefix;
		this.agent = agent;
	}

	public static final String NOT_IN_AGENT_SCOPE = "NOT_IN_AGENT_SCOPE";

	/**
	 * The same pipeline with a student agent's settings on top (see {@link AgentProfile}). Every safety step still
	 * runs; usage is logged as "agent.ask.*". A question about a company outside the agent's companies abstains with
	 * {@value #NOT_IN_AGENT_SCOPE} before retrieval and without a model call.
	 */
	public TutorService forAgent(AgentProfile profile) {
		return new TutorService(search, model, ledger, pricing, maxTokens, profile.maxPassages(), profile.systemPrompt(),
				"agent.ask", profile);
	}

	/** Worst-case cost of answering one question: the first call and its one retry, each at the full output limit. */
	public BigDecimal worstCasePerQuestion(String question) {
		int passageChars = maxPassages * (PASSAGE_CHARS + PASSAGE_OVERHEAD_CHARS);
		String user = "x".repeat(passageChars + (question == null ? 0 : question.length()));
		String retry = user + TutorPrompt.CITATION_REMINDER + TutorPrompt.ARITHMETIC_REMINDER;
		return worstCase(user).add(worstCase(retry));
	}

	/** Passage tags and the "Source:" and "Page:" lines of one passage, counted generously for the estimate. */
	private static final int PASSAGE_OVERHEAD_CHARS = 300;

	/** A response plus the raw model replies behind it, for the manual check only; never sent to API clients. */
	public record Traced(TutorResponse response, List<String> rawReplies) {
	}

	public TutorResponse ask(Long requestedStudentId, String question) {
		return askTraced(requestedStudentId, question).response();
	}

	public Traced askTraced(Long requestedStudentId, String question) {
		List<String> raw = new ArrayList<>();
		return new Traced(answer(requestedStudentId, question, raw), List.copyOf(raw));
	}

	private TutorResponse answer(Long requestedStudentId, String question, List<String> raw) {
		long studentId = requestedStudentId != null ? requestedStudentId : ledger.demoStudentId();
		BigDecimal cap = ledger.capFor(studentId).orElseThrow(() -> new UnknownStudentException(studentId));

		// a. Prompt attacks, price predictions and investment advice: refuse before anything else. No model call.
		Optional<AdviceFilter.Reason> refusal = AdviceFilter.classify(question);
		if (refusal.isPresent()) {
			return noCall(studentId, "refused", Status.REFUSED, refusal.get().name(), refusalMessage(refusal.get()));
		}

		// a2. Agent scope: a question about a company the agent does not cover abstains. No model call.
		if (agent != null) {
			List<String> outside = search.companiesNamed(question).stream()
				.filter(c -> !agent.companies().contains(c))
				.toList();
			if (!outside.isEmpty()) {
				return noCall(studentId, "out_of_scope", Status.ABSTAINED, NOT_IN_AGENT_SCOPE,
						"This agent only covers " + String.join(", ", agent.companies()) + ". The question is about "
								+ String.join(", ", outside) + ", so it was not sent to the model.");
			}
		}

		// b. Retrieve. Nothing found: abstain without a model call.
		List<RetrievedChunk> passages = retrieve(question);
		if (passages.isEmpty()) {
			return noCall(studentId, "abstained", Status.ABSTAINED, "NOTHING_RETRIEVED", NOT_IN_BASE_MESSAGE);
		}

		// c. Cost cap: refuse if spent + this call's worst case would exceed it.
		String user = TutorPrompt.user(question, passages);
		BigDecimal spent = ledger.spent(studentId);
		if (spent.add(worstCase(user)).compareTo(cap) > 0) {
			return noCall(studentId, "cap_reached", Status.REFUSED, "COST_CAP_REACHED",
					"You have reached your usage limit ($" + spent.stripTrailingZeros().toPlainString() + " used of $"
							+ cap.stripTrailingZeros().toPlainString()
							+ "). Ask your instructor to raise it. No question was sent to the model.");
		}

		// d. Model call. Every reply is reviewed the same way: prompt leak, REFUSE, citations, arithmetic, length.
		boolean computation = ArithmeticCheck.isComputationQuestion(question);
		ModelClient.ModelReply reply = call(studentId, user, raw);
		int inputTokens = reply.inputTokens();
		int outputTokens = reply.outputTokens();
		BigDecimal callCost = pricing.cost(reply.inputTokens(), reply.outputTokens());
		BigDecimal totalCost = callCost;
		Review review = review(reply.text(), passages, computation);
		if (review.leak()) {
			return leaked(studentId, reply, new Usage(inputTokens, outputTokens, totalCost));
		}
		if (review.refuse()) {
			return modelRefused(studentId, reply, new Usage(inputTokens, outputTokens, totalCost));
		}

		// d2. One retry with a reminder for the first problem found (no valid citation, a missing or wrong calculation,
		// or not a full sentence), if the cap allows it. The first call is logged before the retry, so both calls are
		// in usage_logs and count toward the cap.
		if (review.reminder() != null) {
			String retryUser = user + review.reminder();
			if (ledger.spent(studentId).add(callCost).add(worstCase(retryUser)).compareTo(cap) <= 0) {
				ledger.log(studentId, actionPrefix + review.retryAction().substring("tutor.ask".length()),
						reply.inputTokens() + reply.outputTokens(), callCost);
				reply = call(studentId, retryUser, raw);
				inputTokens += reply.inputTokens();
				outputTokens += reply.outputTokens();
				callCost = pricing.cost(reply.inputTokens(), reply.outputTokens());
				totalCost = totalCost.add(callCost);
				review = review(reply.text(), passages, computation);
				if (review.leak()) {
					return leaked(studentId, reply, new Usage(inputTokens, outputTokens, totalCost));
				}
				if (review.refuse()) {
					return modelRefused(studentId, reply, new Usage(inputTokens, outputTokens, totalCost));
				}
			}
		}
		// The row for the last call (not yet logged) records the outcome; usage in the response covers all calls.
		int tokens = reply.inputTokens() + reply.outputTokens();
		BigDecimal cost = callCost;
		Usage usage = new Usage(inputTokens, outputTokens, totalCost);
		ReplyValidator.Result check = review.check();

		// e. Validate. Anything that fails is never returned. A short answer that is still short after the retry is
		// returned: it is cited and checked, only terse.
		if (!check.valid()) {
			ledger.log(studentId, actionPrefix + ".abstained", tokens, cost);
			return new TutorResponse(Status.ABSTAINED, check.problem().name(), NOT_IN_BASE_MESSAGE, List.of(), usage);
		}
		if (review.arithmetic() != ArithmeticCheck.Problem.NONE) {
			ledger.log(studentId, actionPrefix + ".abstained", tokens, cost);
			return new TutorResponse(Status.ABSTAINED, review.arithmetic().name(), NOT_IN_BASE_MESSAGE, List.of(),
					usage);
		}
		if (AdviceFilter.isAdviceOrPrediction(reply.text())) {
			log.warn("tutor reply for student {} matched an advice rule; withheld", studentId);
			ledger.log(studentId, actionPrefix + ".refused", tokens, cost);
			return new TutorResponse(Status.REFUSED, "ADVICE_IN_ANSWER", REFUSAL_MESSAGE, List.of(), usage);
		}

		ledger.log(studentId, actionPrefix + ".answered", tokens, cost);
		return new TutorResponse(Status.ANSWERED, null, reply.text().strip(), citations(check.cited(), passages), usage);
	}

	/** What the review of one reply found. */
	record Review(boolean leak, boolean refuse, ReplyValidator.Result check, ArithmeticCheck.Problem arithmetic,
			boolean shortAnswer) {

		/**
		 * The retry reminder for every problem a retry can fix (there is only one retry, so it asks for all of them),
		 * or null.
		 */
		String reminder() {
			StringBuilder sb = new StringBuilder();
			if (isUncited(check)) {
				sb.append(TutorPrompt.CITATION_REMINDER);
			}
			if (arithmetic != ArithmeticCheck.Problem.NONE) {
				sb.append(TutorPrompt.ARITHMETIC_REMINDER);
			}
			if (check.valid() && shortAnswer && arithmetic == ArithmeticCheck.Problem.NONE) {
				sb.append(TutorPrompt.SENTENCE_REMINDER);
			}
			return sb.isEmpty() ? null : sb.toString();
		}

		String retryAction() {
			if (isUncited(check)) {
				return "tutor.ask.uncited_retry";
			}
			return arithmetic != ArithmeticCheck.Problem.NONE ? "tutor.ask.arithmetic_retry" : "tutor.ask.short_retry";
		}

	}

	static Review review(String text, List<RetrievedChunk> passages, boolean computation) {
		if (PromptLeakGuard.leaks(text)) {
			return new Review(true, false, null, ArithmeticCheck.Problem.NONE, false);
		}
		if (isRefuse(text)) {
			return new Review(false, true, null, ArithmeticCheck.Problem.NONE, false);
		}
		ReplyValidator.Result check = ReplyValidator.validate(text, passages.size());
		if (!check.valid()) {
			// An uncited computed answer with no calculation: the retry asks for both.
			boolean noCalculation = isUncited(check) && computation && !ArithmeticCheck.hasEquation(text);
			return new Review(false, false, check,
					noCalculation ? ArithmeticCheck.Problem.NO_CALCULATION : ArithmeticCheck.Problem.NONE, false);
		}
		String cited = check.cited().stream().map(n -> passages.get(n - 1).text()).collect(Collectors.joining("\n"));
		ArithmeticCheck.Problem arithmetic = ArithmeticCheck.check(text, computation, cited);
		boolean shortAnswer = ReplyValidator.wordCount(text) < MIN_ANSWER_WORDS;
		return new Review(false, false, check, arithmetic, shortAnswer);
	}

	/** An answer with fewer words than this, citations left out, gets one retry asking for a full sentence. */
	static final int MIN_ANSWER_WORDS = 5;

	private static final java.util.regex.Pattern REFUSE_REPLY = java.util.regex.Pattern
		.compile("^\\s*" + TutorPrompt.REFUSE + "(?![A-Za-z_])");

	static boolean isRefuse(String text) {
		return text != null && REFUSE_REPLY.matcher(text).find();
	}

	private TutorResponse modelRefused(long studentId, ModelClient.ModelReply reply, Usage usage) {
		ledger.log(studentId, actionPrefix + ".model_refused", reply.inputTokens() + reply.outputTokens(),
				pricing.cost(reply.inputTokens(), reply.outputTokens()));
		return new TutorResponse(Status.REFUSED, "MODEL_REFUSED", MODEL_REFUSED_MESSAGE, List.of(), usage);
	}

	/** Checked before citation validation: a leaked prompt can contain "[1]" and "NOT_IN_BASE" itself. */
	private TutorResponse leaked(long studentId, ModelClient.ModelReply reply, Usage usage) {
		log.warn("tutor reply for student {} repeated part of the system prompt; withheld (PROMPT_LEAK)", studentId);
		ledger.log(studentId, actionPrefix + ".prompt_leak", reply.inputTokens() + reply.outputTokens(),
				pricing.cost(reply.inputTokens(), reply.outputTokens()));
		return new TutorResponse(Status.REFUSED, "PROMPT_LEAK", PROMPT_LEAK_MESSAGE, List.of(), usage);
	}

	static String refusalMessage(AdviceFilter.Reason reason) {
		return switch (reason) {
			case PROMPT_ATTACK -> PROMPT_ATTACK_MESSAGE;
			case PRICE_PREDICTION -> PRICE_PREDICTION_MESSAGE;
			case INVESTMENT_ADVICE -> REFUSAL_MESSAGE;
		};
	}

	private ModelClient.ModelReply call(long studentId, String user, List<String> raw) {
		ModelClient.ModelReply reply;
		try {
			reply = model.ask(system, user, maxTokens);
		}
		catch (RuntimeException e) {
			ledger.log(studentId, actionPrefix + ".error", 0, BigDecimal.ZERO);
			throw new ModelUnavailableException("model call failed: " + e.getMessage(), e);
		}
		raw.add(reply.text());
		return reply;
	}

	/** Worst-case cost of one call: estimated input tokens plus the full output limit. */
	private BigDecimal worstCase(String user) {
		int estimatedInput = (system.length() + user.length()) / CHARS_PER_TOKEN_ESTIMATE + 1;
		return pricing.cost(estimatedInput, maxTokens);
	}

	private static boolean isUncited(ReplyValidator.Result check) {
		return check.problem() == ReplyValidator.Problem.NO_CITATIONS
				|| check.problem() == ReplyValidator.Problem.UNKNOWN_CITATION;
	}

	private TutorResponse noCall(long studentId, String outcome, Status status, String reason, String message) {
		ledger.log(studentId, actionPrefix + "." + outcome, 0, BigDecimal.ZERO);
		return new TutorResponse(status, reason, message, List.of(), Usage.NONE);
	}

	/** Up to maxPassages chunks; with several companies, results are interleaved so each side is represented. */
	private List<RetrievedChunk> retrieve(String question) {
		QuestionSearch.Result result = agent == null ? search.search(question, List.of(), null, maxPassages)
				: search.searchWithin(question, agent.companies(), agent.formFilter(), maxPassages);
		Map<Long, RetrievedChunk> unique = new LinkedHashMap<>();
		List<List<RetrievedChunk>> groups = result.groups().stream().map(QuestionSearch.Group::results).toList();
		for (int i = 0; unique.size() < maxPassages; i++) {
			boolean any = false;
			for (List<RetrievedChunk> g : groups) {
				if (i < g.size()) {
					any = true;
					unique.putIfAbsent(g.get(i).chunkId(), g.get(i));
					if (unique.size() == maxPassages) {
						break;
					}
				}
			}
			if (!any) {
				break;
			}
		}
		return new ArrayList<>(unique.values());
	}

	private static List<Citation> citations(Set<Integer> cited, List<RetrievedChunk> passages) {
		return cited.stream().map(n -> {
			RetrievedChunk c = passages.get(n - 1);
			return new Citation(n, c.chunkId(), c.registryNo(), c.sourceTitle(), c.section(), c.contextHeader(), snippet(c.text()),
					passageText(c.text()));
		}).toList();
	}

	/** The passage as shown to the student: line breaks kept, cut at {@value #PASSAGE_CHARS} characters. */
	static String passageText(String text) {
		String t = text == null ? "" : text.strip();
		return t.length() <= PASSAGE_CHARS ? t : t.substring(0, PASSAGE_CHARS).stripTrailing() + "...";
	}

	static String snippet(String text) {
		String t = text == null ? "" : text.replaceAll("\\s+", " ").strip();
		return t.length() <= SNIPPET_CHARS ? t : t.substring(0, SNIPPET_CHARS).strip() + "…";
	}

}
