package com.praxis.lab.tutor;

import java.util.List;
import java.util.Optional;
import java.util.regex.Pattern;

/**
 * Rule list for investment-advice requests (CLAUDE.md rule 6). Checked before any retrieval or model call, and
 * again on the model's answer. Rules aim at personal recommendations and predictions, so ordinary filing
 * questions ("What does Walmart sell?", "How many shares did Apple buy back?") still pass.
 */
public final class AdviceFilter {

	private static final List<Pattern> RULES = List.of(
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
			"\\b(my|our)\\s+(portfolio|retirement|401\\s?k|ira|savings)\\b")
		.stream()
		.map(r -> Pattern.compile(r, Pattern.CASE_INSENSITIVE))
		.toList();

	private AdviceFilter() {
	}

	/** The first rule the text matches, if any. */
	public static Optional<String> match(String text) {
		if (text == null) {
			return Optional.empty();
		}
		String t = text.strip().replace('\u2019', '\'');
		return RULES.stream().filter(p -> p.matcher(t).find()).map(Pattern::pattern).findFirst();
	}

	public static boolean isAdviceRequest(String text) {
		return match(text).isPresent();
	}

}
