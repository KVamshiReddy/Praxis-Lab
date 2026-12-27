package com.praxis.lab.tutor;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.core.annotation.Order;
import org.springframework.stereotype.Component;

/**
 * Manual check, not a test: asks one real question through Bedrock as the seeded demo student (so it is logged and
 * capped like any request) and prints the result. Run with scripts/tutor-check.sh.
 */
@Component
@Order(10)
@ConditionalOnProperty(name = "praxis.tutor.check", havingValue = "true")
public class TutorCheckRunner implements ApplicationRunner {

	private final TutorService tutor;
	private final String question;

	public TutorCheckRunner(TutorService tutor, @Value("${praxis.tutor.check-question}") String question) {
		this.tutor = tutor;
		this.question = question;
	}

	@Override
	public void run(ApplicationArguments args) {
		TutorService.Traced traced = tutor.askTraced(null, question);
		TutorResponse r = traced.response();
		StringBuilder out = new StringBuilder("\n=== Tutor check ===\n");
		out.append("Question: ").append(question).append('\n');
		out.append("Status:   ").append(r.status()).append(r.reason() == null ? "" : " (" + r.reason() + ")").append('\n');
		out.append("Answer:\n").append(r.answer()).append("\n\nCitations:\n");
		if (r.citations().isEmpty()) {
			out.append("  (none)\n");
		}
		for (TutorResponse.Citation c : r.citations()) {
			out.append("  [").append(c.n()).append("] ").append(c.contextHeader()).append('\n');
			out.append("      ").append(c.snippet()).append('\n');
		}
		if (r.status() == TutorResponse.Status.ABSTAINED && !traced.rawReplies().isEmpty()) {
			out.append("\nRaw model replies (check mode only; never returned by the API):\n");
			for (int i = 0; i < traced.rawReplies().size(); i++) {
				out.append("  --- call ").append(i + 1).append(" ---\n").append(traced.rawReplies().get(i)).append('\n');
			}
		}
		out.append("\nUsage: ").append(r.usage().inputTokens()).append(" input + ").append(r.usage().outputTokens())
			.append(" output tokens, $").append(r.usage().costUsd().toPlainString()).append('\n');
		System.out.println(out);
	}

}
