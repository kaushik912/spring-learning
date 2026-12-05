package com.kaushik.transferlab;

import java.math.BigDecimal;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service("ATOMIC")
public class AtomicTransferService implements TransferService {

	private final AccountRepository accounts;
	private final FailureHook failureHook;

	public AtomicTransferService(AccountRepository accounts, FailureHook failureHook) {
		this.accounts = accounts;
		this.failureHook = failureHook;
	}

	@Override
	@Transactional
	public void transfer(long fromId, long toId, BigDecimal amount) {
		// Each UPDATE takes a row lock until commit. Apply lowest id first so
		// A->B and B->A acquire locks in the same order (no deadlock).
		if (fromId < toId) {
			debit(fromId, amount);
			failureHook.afterDebit();
			credit(toId, amount);
		} else {
			// Credit target has the lower id: it must be touched first.
			// Missing target is detected here, before any debit happens.
			credit(toId, amount);
			debit(fromId, amount);
			failureHook.afterDebit();
		}
	}

	private void debit(long id, BigDecimal amount) {
		if (accounts.debit(id, amount) != 1) {
			throw new InsufficientFundsException("balance too low (or unknown account) " + id);
		}
	}

	private void credit(long id, BigDecimal amount) {
		if (accounts.credit(id, amount) != 1) {
			// Throwing rolls back the whole transaction, including any debit already applied.
			throw new IllegalArgumentException("unknown account " + id);
		}
	}
}
