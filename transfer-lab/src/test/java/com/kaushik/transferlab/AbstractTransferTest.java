package com.kaushik.transferlab;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.ConcurrentLinkedQueue;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.testcontainers.postgresql.PostgreSQLContainer;

/** Shared scenarios; each strategy's test class only supplies its TransferService. */
@SpringBootTest
abstract class AbstractTransferTest {

	// One container for the whole test run (started once, reaped by Ryuk at JVM exit).
	static final PostgreSQLContainer POSTGRES = new PostgreSQLContainer("postgres:17");

	static {
		POSTGRES.start();
	}

	@DynamicPropertySource
	static void datasource(DynamicPropertyRegistry registry) {
		registry.add("spring.datasource.url", POSTGRES::getJdbcUrl);
		registry.add("spring.datasource.username", POSTGRES::getUsername);
		registry.add("spring.datasource.password", POSTGRES::getPassword);
	}

	@Autowired
	protected JdbcTemplate jdbc;
	@Autowired
	protected FailureHook failureHook;

	protected abstract TransferService service();

	record Outcome(int ok, int insufficient, List<Throwable> other) {
	}

	@BeforeEach
	void resetBalances() {
		jdbc.update("update account set balance = 1000, version = 0 where id in (1, 2)");
		failureHook.setFailAfterDebit(false);
	}

	@Test
	void concurrentSameDirection_exactlyTenSucceed() throws Exception {
		List<Runnable> tasks = new ArrayList<>();
		for (int i = 0; i < 20; i++) {
			tasks.add(() -> service().transfer(1, 2, new BigDecimal("100")));
		}
		Outcome outcome = runTogether(tasks);

		assertThat(outcome.other()).isEmpty();
		assertThat(outcome.ok()).isEqualTo(10);
		assertThat(outcome.insufficient()).isEqualTo(10);
		assertThat(balance(1)).isEqualByComparingTo("0");
		assertThat(balance(2)).isEqualByComparingTo("2000");
		assertInvariants();
	}

	@Test
	void concurrentOppositeDirection_noDeadlock() throws Exception {
		List<Runnable> tasks = new ArrayList<>();
		for (int i = 0; i < 10; i++) {
			tasks.add(() -> service().transfer(1, 2, new BigDecimal("10")));
			tasks.add(() -> service().transfer(2, 1, new BigDecimal("10")));
		}
		// runTogether fails if the pool doesn't finish in time (deadlock).
		Outcome outcome = runTogether(tasks);

		// A DB-detected deadlock would show up here as a failed transfer.
		assertThat(outcome.other()).isEmpty();
		assertThat(outcome.ok()).isEqualTo(20);
		assertInvariants();
	}

	@Test
	void failureAfterDebit_rollsBackDebit() {
		failureHook.setFailAfterDebit(true);
		try {
			assertThatThrownBy(() -> service().transfer(1, 2, new BigDecimal("100")))
					.isInstanceOf(IllegalStateException.class);
		} finally {
			failureHook.setFailAfterDebit(false);
		}
		assertThat(balance(1)).isEqualByComparingTo("1000");
		assertThat(balance(2)).isEqualByComparingTo("1000");
		assertInvariants();
	}

	/** Releases all tasks at the same instant and waits for them (15s cap). */
	protected Outcome runTogether(List<Runnable> tasks) throws InterruptedException {
		ExecutorService pool = Executors.newFixedThreadPool(tasks.size());
		CountDownLatch ready = new CountDownLatch(tasks.size());
		CountDownLatch go = new CountDownLatch(1);
		AtomicInteger ok = new AtomicInteger();
		AtomicInteger insufficient = new AtomicInteger();
		ConcurrentLinkedQueue<Throwable> other = new ConcurrentLinkedQueue<>();
		try {
			for (Runnable task : tasks) {
				pool.submit(() -> {
					ready.countDown();
					try {
						go.await();
						task.run();
						ok.incrementAndGet();
					} catch (InsufficientFundsException e) {
						insufficient.incrementAndGet();
					} catch (Throwable e) {
						other.add(e);
					}
				});
			}
			ready.await();
			go.countDown();
			pool.shutdown();
			assertThat(pool.awaitTermination(15, TimeUnit.SECONDS)).as("finished in time (deadlock?)").isTrue();
		} finally {
			pool.shutdownNow();
		}
		return new Outcome(ok.get(), insufficient.get(), new ArrayList<>(other));
	}

	protected BigDecimal balance(long id) {
		return jdbc.queryForObject("select balance from account where id = ?", BigDecimal.class, id);
	}

	/** Money is conserved and nothing goes negative. */
	protected void assertInvariants() {
		assertThat(balance(1).add(balance(2))).isEqualByComparingTo("2000");
		assertThat(balance(1)).isGreaterThanOrEqualTo(BigDecimal.ZERO);
		assertThat(balance(2)).isGreaterThanOrEqualTo(BigDecimal.ZERO);
	}
}
