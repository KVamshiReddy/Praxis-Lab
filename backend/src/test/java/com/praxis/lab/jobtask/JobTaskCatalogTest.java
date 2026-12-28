package com.praxis.lab.jobtask;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.nio.file.Path;
import java.util.List;

import org.junit.jupiter.api.Test;

class JobTaskCatalogTest {

	private final JobTaskCatalog catalog = JobTaskCatalog.load(Path.of("config/job-tasks.yml"));

	@Test
	void hasTheFourTasks() {
		assertThat(catalog.all()).extracting(JobTask::id).containsExactly("T1", "T2", "T3", "T4");
		assertThat(catalog.find("t2")).get().extracting(JobTask::companies).isEqualTo(List.of("Apple", "Microsoft"));
		assertThat(catalog.all()).allSatisfy(t -> {
			assertThat(t.brief()).isNotBlank().doesNotContain("\n");
			assertThat(t.checks()).isNotEmpty();
			assertThat(t.traps()).isNotEmpty().allSatisfy(trap -> assertThat(trap.keywords()).isNotEmpty());
		});
	}

	@Test
	void everyCheckNamesItsSourceChunk() {
		assertThat(catalog.all().stream().flatMap(t -> t.checks().stream()))
			.allSatisfy(c -> assertThat(c.sourceNote()).as(c.id()).containsPattern("chunks? \\d{5}"));
	}

	@Test
	void microsoftFactSheetHasEightFiguresAndTheRisks() {
		JobTask t1 = catalog.find("T1").orElseThrow();
		assertThat(t1.checks().stream().filter(JobTask.Check::isFigure)).hasSize(8);
		assertThat(t1.check("T1-C1")).get().extracting(JobTask.Check::number).isEqualTo("331,839");
		assertThat(t1.check("T1-C7")).get().extracting(JobTask.Check::expectedText).isEqualTo("$17.95");
		assertThat(t1.check("T1-C9")).get().extracting(JobTask.Check::isFigure).isEqualTo(false);
	}

	@Test
	void theTrapsTheBriefsAskFor() {
		JobTask.Trap t2 = catalog.find("T2").orElseThrow().traps().get(0);
		assertThat(t2.notice()).contains("September 26, 2026").contains("June 30, 2026");
		assertThat(t2.keywords()).contains("september 26", "june 30");
		assertThat(catalog.find("T3").orElseThrow().traps().get(0).text()).isEqualTo("The claim is false.");
	}

	@Test
	void rejectsAFigureWithoutAUnitAndDuplicateIds() {
		String noUnit = """
				- id: X
				  title: t
				  brief: b
				  companies: [Apple]
				  checks: [{id: X-1, label: l, number: "1", source_note: chunk 1}]
				  traps: []
				""";
		assertThatThrownBy(() -> JobTaskCatalog.parse(noUnit)).hasMessageContaining("unit");
		String dup = """
				- {id: X, title: t, brief: b, companies: [], checks: [], traps: []}
				- {id: X, title: t, brief: b, companies: [], checks: [], traps: []}
				""";
		assertThatThrownBy(() -> JobTaskCatalog.parse(dup)).hasMessageContaining("duplicate task id");
	}

}
