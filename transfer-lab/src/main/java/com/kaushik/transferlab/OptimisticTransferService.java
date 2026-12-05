package com.kaushik.transferlab;

import java.math.BigDecimal;
import org.springframework.dao.OptimisticLockingFailureException;
import org.springframework.stereotype.Service;

/**
 * Deliberately NOT @Transactional. The retry loop must wrap the transaction, and the
 * version conflict is thrown when the transaction commits. If the loop lived inside the
 * same bean as the @Transactional method, the call would be a self-invocation: it bypasses
 * the Spring proxy, so no new transaction per attempt (and the exception would surface
 * only after the outer method ends). Hence the transaction lives in a separate bean.
 */
@Service("OPTIMISTIC")
public class OptimisticTransferService implements TransferService {

	// Bounded, but generous: with N threads fighting for one row at least one wins per
	// round, so a thread needs at most N attempts. 25 covers the 20-thread test.
	private static final int MAX_ATTEMPTS = 25;

	private final OptimisticTransferTx tx;

	public OptimisticTransferService(OptimisticTransferTx tx) {
		this.tx = tx;
	}

	@Override
	public void transfer(long fromId, long toId, BigDecimal amount) {
		for (int attempt = 1; ; attempt++) {
			try {
				tx.attempt(fromId, toId, amount); // fresh transaction through the proxy
				return;
			} catch (OptimisticLockingFailureException e) {
				if (attempt == MAX_ATTEMPTS) {
					throw e; // give up: contention too high
				}
				// Conflict: someone else committed first. Re-read and retry.
			}
		}
	}
}
