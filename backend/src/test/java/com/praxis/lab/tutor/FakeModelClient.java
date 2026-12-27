package com.praxis.lab.tutor;

import java.util.ArrayList;
import java.util.List;
import java.util.function.Function;

/** Test double: records each call and answers from a function of the user message. */
public class FakeModelClient implements ModelClient {

	public record Call(String system, String user, int maxTokens) {
	}

	public final List<Call> calls = new ArrayList<>();
	private final Function<String, String> reply;
	private final int inputTokens;
	private final int outputTokens;

	public FakeModelClient(Function<String, String> reply, int inputTokens, int outputTokens) {
		this.reply = reply;
		this.inputTokens = inputTokens;
		this.outputTokens = outputTokens;
	}

	public static FakeModelClient replying(String text) {
		return new FakeModelClient(u -> text, 1200, 150);
	}

	@Override
	public ModelReply ask(String system, String user, int maxTokens) {
		calls.add(new Call(system, user, maxTokens));
		return new ModelReply(reply.apply(user), inputTokens, outputTokens);
	}

}
