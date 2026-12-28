package com.praxis.lab.jobtask;

import static org.assertj.core.api.Assertions.assertThat;

import java.math.BigDecimal;
import java.util.List;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.transaction.annotation.Transactional;

import com.praxis.lab.jobtask.TaskAttempt.CheckRow;
import com.praxis.lab.jobtask.TaskAttempt.CheckStatus;
import com.praxis.lab.tutor.TutorResponse;
import com.praxis.lab.tutor.UsageLedger;

/** Round trip through Postgres (V8). Each test runs in a transaction that is rolled back, so no rows are left. */
@SpringBootTest
@Transactional
class JdbcTaskAttemptStoreTests {

	@Autowired
	JdbcTaskAttemptStore store;

	@Autowired
	UsageLedger ledger;

	@Test
	void savesAndReadsAnAttemptWithItsQuestionsAndEvents() {
		long student = ledger.demoStudentId();
		long id = store.create("T1", student);
		store.save(id, "answer text", new TaskAttempt.Reflections("a", "b", "c"),
				List.of(new CheckRow("T1-C1", "Revenue", "$331,839 million", CheckStatus.VERIFIED, "from the 10-K"),
						new CheckRow(null, "Other", "x", CheckStatus.NOT_VERIFIED, "")));
		TutorResponse response = new TutorResponse(TutorResponse.Status.ANSWERED, null, "Revenue was $331,839 million [1].",
				List.of(new TutorResponse.Citation(1, 17127, 3, "Microsoft 10-K", "Item 8 Financial Statements",
						"Microsoft Corporation | 10-K | FY ended 2026-06-30 | Item 8 Financial Statements", "snip",
						"Total revenue | 2026 | 331,839")),
				new TutorResponse.Usage(1000, 20, new BigDecimal("0.000163")));
		store.addQuestion(id, "What was revenue?", response);
		store.addEvent(id, "citation_opened", 17127);

		TaskAttempt a = store.find(id).orElseThrow();
		assertThat(a.studentId()).isEqualTo(student);
		assertThat(a.status()).isEqualTo(TaskAttempt.Status.DRAFT);
		assertThat(a.checks()).hasSize(2).first().satisfies(c -> {
			assertThat(c.checkId()).isEqualTo("T1-C1");
			assertThat(c.status()).isEqualTo(CheckStatus.VERIFIED);
		});
		assertThat(a.checks().get(1).checkId()).isNull();
		assertThat(a.reflections()).isEqualTo(new TaskAttempt.Reflections("a", "b", "c"));
		assertThat(store.questions(id)).singleElement().satisfies(q -> {
			assertThat(q.response().citations()).containsExactlyElementsOf(response.citations());
			assertThat(q.response().usage().costUsd()).isEqualByComparingTo("0.000163");
		});
		assertThat(store.events(id)).singleElement().extracting(TaskAttempt.Event::chunkId).isEqualTo(17127L);

		store.save(id, "", TaskAttempt.Reflections.EMPTY, List.of());
		assertThat(store.find(id).orElseThrow().checks()).isEmpty();
		store.submit(id);
		assertThat(store.find(id).orElseThrow().submittedAt()).isNotNull();
	}

}
