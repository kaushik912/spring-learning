package com.kaushik.transferlab;

import static org.assertj.core.api.Assertions.assertThat;

import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;

/**
 * DEMO OF THE BUG, not a strategy. Plain check-then-act: no lock, no @Version, no atomic UPDATE.
 * This test PASSES when the invariant is violated, i.e. when updates are lost.
 */
@SpringBootTest
class UnsafeBaselineTest {

	@DynamicPropertySource
	static void datasource(DynamicPropertyRegistry registry) {
		AbstractTransferTest.datasource(registry); // reuse the shared Postgres container
	}

	@Autowired
	JdbcTemplate jdbc;

	@Test
	void unsafeBaseline_losesUpdates() throws Exception {
		boolean violated = false;
		for (int round = 0; round < 10 && !violated; round++) {
			jdbc.update("update account set balance = 1000, version = 0 where id in (1, 2)");
			race();
			BigDecimal total = balance(1).add(balance(2));
			// Lost updates: money is created or destroyed, or a balance goes negative.
			violated = total.compareTo(new BigDecimal("2000")) != 0
					|| balance(1).signum() < 0 || balance(2).signum() < 0;
		}
		assertThat(violated).as("expected lost updates (races are probabilistic)").isTrue();
	}

	private void race() throws InterruptedException {
		ExecutorService pool = Executors.newFixedThreadPool(20);
		CountDownLatch ready = new CountDownLatch(20);
		CountDownLatch go = new CountDownLatch(1);
		List<Runnable> tasks = new ArrayList<>();
		for (int i = 0; i < 20; i++) {
			tasks.add(() -> unsafeTransfer(1, 2, new BigDecimal("100")));
		}
		for (Runnable task : tasks) {
			pool.submit(() -> {
				ready.countDown();
				try {
					go.await();
					task.run();
				} catch (InterruptedException ignored) {
					Thread.currentThread().interrupt();
				}
			});
		}
		ready.await();
		go.countDown();
		pool.shutdown();
		pool.awaitTermination(15, TimeUnit.SECONDS);
	}

	/** The bug: read, decide, then write an absolute value. Another thread can slip in between. */
	private void unsafeTransfer(long fromId, long toId, BigDecimal amount) {
		BigDecimal from = balance(fromId);
		if (from.compareTo(amount) < 0) {
			return;
		}
		BigDecimal to = balance(toId);
		jdbc.update("update account set balance = ? where id = ?", from.subtract(amount), fromId);
		jdbc.update("update account set balance = ? where id = ?", to.add(amount), toId);
	}

	private BigDecimal balance(long id) {
		return jdbc.queryForObject("select balance from account where id = ?", BigDecimal.class, id);
	}
}
