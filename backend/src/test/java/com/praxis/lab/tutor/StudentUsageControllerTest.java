package com.praxis.lab.tutor;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.math.BigDecimal;
import java.util.Map;
import java.util.Optional;

import org.junit.jupiter.api.Test;
import org.springframework.http.HttpStatus;
import org.springframework.web.server.ResponseStatusException;

class StudentUsageControllerTest {

	private static final class Ledger implements UsageLedger {

		final Map<Long, BigDecimal> caps = Map.of(7L, new BigDecimal("1.00"), 8L, new BigDecimal("0.50"));

		final Map<Long, BigDecimal> spent = Map.of(7L, new BigDecimal("0.0123456789"), 8L, new BigDecimal("0.75"));

		@Override
		public Optional<BigDecimal> capFor(long studentId) {
			return Optional.ofNullable(caps.get(studentId));
		}

		@Override
		public BigDecimal spent(long studentId) {
			return spent.getOrDefault(studentId, BigDecimal.ZERO);
		}

		@Override
		public void log(long studentId, String action, int tokens, BigDecimal cost) {
			throw new UnsupportedOperationException();
		}

		@Override
		public long demoStudentId() {
			return 7;
		}

		@Override
		public Optional<Long> seededStudentId(String email) {
			return Optional.empty();
		}

	}

	private final StudentUsageController controller = new StudentUsageController(new Ledger());

	@Test
	void returnsUsedCapAndRemainingInUsd() {
		StudentUsageController.StudentUsage u = controller.usage("7");
		assertThat(u.studentId()).isEqualTo(7);
		assertThat(u.usedUsd()).isEqualByComparingTo("0.012346");
		assertThat(u.capUsd()).isEqualByComparingTo("1.00");
		assertThat(u.remainingUsd()).isEqualByComparingTo("0.987654");
	}

	@Test
	void demoMeansTheSeededDemoStudent() {
		assertThat(controller.usage("demo").studentId()).isEqualTo(7);
	}

	@Test
	void remainingNeverGoesBelowZero() {
		assertThat(controller.usage("8").remainingUsd()).isEqualByComparingTo("0");
	}

	@Test
	void unknownStudentIs404AndABadIdIs400() {
		assertThatThrownBy(() -> controller.usage("99")).isInstanceOfSatisfying(ResponseStatusException.class,
				e -> assertThat(e.getStatusCode()).isEqualTo(HttpStatus.NOT_FOUND));
		assertThatThrownBy(() -> controller.usage("abc")).isInstanceOfSatisfying(ResponseStatusException.class,
				e -> assertThat(e.getStatusCode()).isEqualTo(HttpStatus.BAD_REQUEST));
	}

}
