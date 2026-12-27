package com.praxis.lab.tutor;

/** One text-in, text-out model call. Implementations must report the token usage the provider returns. */
public interface ModelClient {

	record ModelReply(String text, int inputTokens, int outputTokens) {
	}

	ModelReply ask(String system, String user, int maxTokens);

}
