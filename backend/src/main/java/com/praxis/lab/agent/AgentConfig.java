package com.praxis.lab.agent;

import java.nio.file.Path;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.context.event.ApplicationReadyEvent;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.context.event.EventListener;

import com.praxis.lab.retrieval.CompanyResolver;
import com.praxis.lab.tutor.TutorService;
import com.praxis.lab.tutor.UsageLedger;
import com.praxis.lab.tutor.gold.GoldSet;

@Configuration
class AgentConfig {

	private static final Logger log = LoggerFactory.getLogger(AgentConfig.class);

	/** The held-out pool, read once. Used only to test student agents, never to tune the tutor. */
	@Bean
	HeldoutPool heldoutPool(@Value("${praxis.gold-heldout-file}") String file) {
		return new HeldoutPool(GoldSet.load(Path.of(file)));
	}

	/** One background thread: runs are asked one question at a time, in the order they were started. */
	@Bean(destroyMethod = "shutdownNow")
	ExecutorService agentRunExecutor() {
		return Executors.newSingleThreadExecutor(r -> {
			Thread t = new Thread(r, "agent-run");
			t.setDaemon(true);
			return t;
		});
	}

	@Bean
	AgentService agentService(JdbcAgentStore store, UsageLedger ledger, CompanyResolver companies, TutorService tutor) {
		return new AgentService(store, ledger, companies, tutor);
	}

	@Bean
	AgentRunService agentRunService(JdbcAgentStore store, AgentService agents, TutorService tutor, UsageLedger ledger,
			HeldoutPool pool, @Qualifier("agentRunExecutor") ExecutorService executor) {
		return new AgentRunService(store, agents, tutor, ledger, pool, executor);
	}

	@Bean
	AgentReportService agentReportService(JdbcAgentStore store, AgentService agents, AgentRunService runs,
			UsageLedger ledger) {
		return new AgentReportService(store, agents, runs, ledger);
	}

	/** A run left RUNNING when the server stopped can never finish. */
	@EventListener(ApplicationReadyEvent.class)
	void failStaleRuns(ApplicationReadyEvent event) {
		int n = event.getApplicationContext().getBean(JdbcAgentStore.class).failStaleRuns();
		if (n > 0) {
			log.warn("marked {} agent run(s) left running by a previous server as FAILED", n);
		}
	}

}
