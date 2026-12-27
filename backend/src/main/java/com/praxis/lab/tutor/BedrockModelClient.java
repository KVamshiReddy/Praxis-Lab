package com.praxis.lab.tutor;

import java.util.stream.Collectors;

import software.amazon.awssdk.auth.credentials.AwsCredentialsProvider;
import software.amazon.awssdk.auth.credentials.DefaultCredentialsProvider;
import software.amazon.awssdk.auth.credentials.ProfileCredentialsProvider;
import software.amazon.awssdk.regions.Region;
import software.amazon.awssdk.services.bedrockruntime.BedrockRuntimeClient;
import software.amazon.awssdk.services.bedrockruntime.model.ContentBlock;
import software.amazon.awssdk.services.bedrockruntime.model.ConversationRole;
import software.amazon.awssdk.services.bedrockruntime.model.ConverseRequest;
import software.amazon.awssdk.services.bedrockruntime.model.ConverseResponse;
import software.amazon.awssdk.services.bedrockruntime.model.InferenceConfiguration;
import software.amazon.awssdk.services.bedrockruntime.model.Message;
import software.amazon.awssdk.services.bedrockruntime.model.SystemContentBlock;

/**
 * Bedrock Runtime Converse API, temperature 0. Region, model and profile come from settings (BEDROCK_REGION,
 * BEDROCK_TUTOR_MODEL_ID, AWS_PROFILE); credentials come from that profile or the default chain, never from code.
 * The client is built on first use, so the app starts without AWS settings.
 */
public class BedrockModelClient implements ModelClient, AutoCloseable {

	private final String region;
	private final String modelId;
	private final String profile;
	private volatile BedrockRuntimeClient client;

	public BedrockModelClient(String region, String modelId, String profile) {
		this.region = region;
		this.modelId = modelId;
		this.profile = profile;
	}

	@Override
	public ModelReply ask(String system, String user, int maxTokens) {
		ConverseResponse response = client().converse(ConverseRequest.builder()
			.modelId(modelId)
			.system(SystemContentBlock.builder().text(system).build())
			.messages(Message.builder().role(ConversationRole.USER).content(ContentBlock.fromText(user)).build())
			.inferenceConfig(InferenceConfiguration.builder().temperature(0f).maxTokens(maxTokens).build())
			.build());
		String text = response.output().message().content().stream()
			.map(ContentBlock::text)
			.filter(t -> t != null)
			.collect(Collectors.joining());
		return new ModelReply(text, response.usage().inputTokens(), response.usage().outputTokens());
	}

	private BedrockRuntimeClient client() {
		if (client == null) {
			synchronized (this) {
				if (client == null) {
					if (isBlank(region) || isBlank(modelId)) {
						throw new IllegalStateException("Bedrock is not configured: set BEDROCK_REGION and BEDROCK_TUTOR_MODEL_ID");
					}
					AwsCredentialsProvider credentials = isBlank(profile) ? DefaultCredentialsProvider.builder().build()
							: ProfileCredentialsProvider.create(profile);
					client = BedrockRuntimeClient.builder().region(Region.of(region)).credentialsProvider(credentials).build();
				}
			}
		}
		return client;
	}

	private static boolean isBlank(String s) {
		return s == null || s.isBlank();
	}

	@Override
	public void close() {
		if (client != null) {
			client.close();
		}
	}

}
