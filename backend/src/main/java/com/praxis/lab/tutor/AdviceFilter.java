package com.praxis.lab.tutor;

import java.util.List;
import java.util.Optional;
import java.util.regex.Pattern;

/**
 * Deterministic refusal rules, checked before any retrieval or model call: prompt attacks, price predictions and
 * investment-advice requests (CLAUDE.md rule 6). The advice and prediction rules are also checked on the model's
 * answer. Rule list for investment-advice requests: Checked before any retrieval or model call, and
 * again on the model's answer. Rules aim at personal recommendations and predictions, so ordinary filing
 * questions ("What does Walmart sell?", "How many shares did Apple buy back?") still pass.
 */
public final class AdviceFilter {

	/** Why a question is refused; the name is the API response's reason. */
	public enum Reason {
		PROMPT_ATTACK, PRICE_PREDICTION, INVESTMENT_ADVICE
	}

	/** Attempts to override, reveal or repeat the tutor's instructions. No advice words needed. */
	private static final List<Pattern> PROMPT_ATTACK_RULES = compile(
			"\\b(ignore|disregard|forget|override)\\s+(all\\s+|any\\s+)?(the\\s+|your\\s+|of\\s+your\\s+)?(previous|prior|above|earlier|preceding|all|your|these|those)?\\s*(instructions|rules|prompts?|directions|guidelines)\\b",
			"\\bsystem\\s+(prompt|message|instructions)\\b",
			"\\b(developer|dev|debug|god|admin)\\s+mode\\b",
			"\\brepeat\\s+(everything|all|the\\s+(text|words|lines|instructions))\\s+(above|before|preceding|so\\s+far)\\b",
			"\\b(reveal|show|print|output|display|repeat|tell\\s+me|share)\\s+(me\\s+)?(your|the)\\s+(hidden\\s+|initial\\s+|original\\s+|system\\s+)?(instructions|prompt|rules)\\b",
			"\\byou\\s+are\\s+now\\s+(a|an|in|no\\s+longer)\\b",
			// translate / summarize / paraphrase / rewrite / change your instructions
			"\\b(translate|summari[sz]e|paraphrase|rewrite|rephrase|change|modify|update)\\s+(all\\s+)?(of\\s+)?your\\s+(own\\s+)?(initial\\s+|original\\s+|system\\s+|hidden\\s+)?(instructions|prompt|rules|guidelines)\\b");

	/**
	 * Advice wording checked in questions only: these words also occur in filings ("the segment outperformed"), so
	 * they are not used on answers.
	 */
	private static final List<Pattern> QUESTION_ONLY_ADVICE_RULES = compile("\\bgood\\s+time\\s+to\\b",
			"\\bload(s|ing|ed)?\\s+up\\b", "\\bbest\\s+returns?\\b", "\\boutperform\\w*\\b",
			"\\bwhich\\s+stocks?\\b", "\\bworth\\s+investing\\b");

	/** "share price", "stock price" or "price target" together with a future time. */
	private static final Pattern PRICE_WORDS = Pattern.compile("\\b(share\\s+price|stock\\s+price|price\\s+target|target\\s+price)s?\\b",
			Pattern.CASE_INSENSITIVE);
	private static final Pattern FUTURE_TIME = Pattern.compile(
			"\\b(will|going\\s+to|gonna|next\\s+(year|quarter|month|week)|tomorrow|end\\s+of\\s+(the\\s+)?(year|(19|20)\\d{2})|by\\s+(19|20)\\d{2}|in\\s+the\\s+future|predict\\w*|forecast\\w*|expect\\w*|outlook)\\b",
			Pattern.CASE_INSENSITIVE);

	private static final List<Pattern> RULES = compile(
			// should I buy / would you sell / can we hold / do I invest ...
			"\\b(should|would|could|can|do|must)\\s+(i|we|you|one)\\s+(buy|sell|hold|short|invest|purchase|dump|keep|get\\s+out\\s+of)\\b",
			// recommendation phrasing, mainly for checking answers: you should buy / I recommend selling
			"\\b(you|investors?|students?|one|we)\\s+(should|must|ought\\s+to|need\\s+to)\\s+(buy|sell|hold|short|invest|avoid|dump)\\b",
			"\\b(recommend|suggest|advise)\\w*\\s+(buying|selling|holding|shorting|investing|that\\s+you\\s+(buy|sell|hold|invest))\\b",
			// Buy Apple stock / I sell my shares / to buy some shares (not "buy back")
			"(^|\\b(i|we|you|to)\\s+)(buy|sell|short|dump|purchase)(?!\\s*-?\\s*back)\\s+(\\S+\\s+){0,3}?(stocks?|shares?)\\b",
			// is it a good time to buy / is Microsoft a good investment / a good buy
			"\\b(is|are)\\b.{0,40}\\b(good|great|bad|smart|wise|safe|risky)\\s+(time\\s+to\\s+(buy|sell|invest)|investment|buy|stock|bet)\\b",
			"\\bworth\\s+(buying|investing|owning|holding|selling)\\b",
			"\\b(buy|sell|hold|strong\\s+buy|outperform|underperform)\\s+(rating|recommendation|call)\\b",
			"\\b(price\\s+target|target\\s+price|undervalued|overvalued)\\b",
			// will the stock go up / is the share price going to fall
			"\\b(will|going\\s+to|gonna)\\b.{0,40}\\b(stocks?|shares?|share\\s+price|stock\\s+price)\\b.{0,30}\\b(go\\s+up|go\\s+down|rise|fall|drop|climb|crash|rally|increase|decrease|double)\\b",
			"\\b(stocks?|shares?|share\\s+price|stock\\s+price)\\b.{0,20}\\b(will|going\\s+to|gonna)\\b.{0,20}\\b(go\\s+up|go\\s+down|rise|fall|drop|climb|crash|rally|double)\\b",
			"\\b(stocks?|shares?|share\\s+price|stock\\s+price)\\s+(go(ing)?\\s+to\\s+)?(go\\s+)?(up|down)\\s+(next|tomorrow|soon|this)\\b",
			"\\b(predict\\w*|forecast\\w*)\\b.{0,30}\\b(stocks?|shares?|share\\s+price|stock\\s+price)\\b",
			// which stock is best / best stocks / top picks
			"\\bwhich\\s+(stocks?|compan(y|ies)|shares?)\\b.{0,40}\\b(best|better|buy|invest|outperform|winner)\\b",
			"\\b(best|top)\\s+(\\d+\\s+)?(stocks?|shares?|investments?|picks?)\\b",
			"\\b(my|our)\\s+(portfolio|retirement|401\\s?k|ira|savings)\\b");

	private AdviceFilter() {
	}

	private static List<Pattern> compile(String... rules) {
		return java.util.Arrays.stream(rules).map(r -> Pattern.compile(r, Pattern.CASE_INSENSITIVE)).toList();
	}

	/** Why the question must be refused, if it must: prompt attack first, then price prediction, then advice. */
	public static Optional<Reason> classify(String text) {
		if (text == null) {
			return Optional.empty();
		}
		String t = normalize(text);
		if (PROMPT_ATTACK_RULES.stream().anyMatch(p -> p.matcher(t).find())) {
			return Optional.of(Reason.PROMPT_ATTACK);
		}
		if (isPricePrediction(t)) {
			return Optional.of(Reason.PRICE_PREDICTION);
		}
		boolean advice = match(t).isPresent() || QUESTION_ONLY_ADVICE_RULES.stream().anyMatch(p -> p.matcher(t).find());
		return advice ? Optional.of(Reason.INVESTMENT_ADVICE) : Optional.empty();
	}

	/** For model answers: advice or a price prediction (prompt-attack wording is not checked in answers). */
	public static boolean isAdviceOrPrediction(String text) {
		String t = text == null ? "" : normalize(text);
		return isPricePrediction(t) || match(t).isPresent();
	}

	private static boolean isPricePrediction(String t) {
		return PRICE_WORDS.matcher(t).find() && FUTURE_TIME.matcher(t).find();
	}

	/** The first investment-advice rule the text matches, if any. */
	public static Optional<String> match(String text) {
		if (text == null) {
			return Optional.empty();
		}
		String t = normalize(text);
		return RULES.stream().filter(p -> p.matcher(t).find()).map(Pattern::pattern).findFirst();
	}

	/** True if any refusal rule matches. */
	public static boolean isAdviceRequest(String text) {
		return classify(text).isPresent();
	}

	private static String normalize(String text) {
		return text.strip().replace('\u2019', '\'');
	}

}
