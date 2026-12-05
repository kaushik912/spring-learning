package com.kaushik.transferlab;

import java.math.BigDecimal;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

/** One attempt = one transaction. Retrying is the caller's job (OptimisticTransferService). */
@Component
public class OptimisticTransferTx {

	private final AccountRepository accounts;
	private final FailureHook failureHook;

	public OptimisticTransferTx(AccountRepository accounts, FailureHook failureHook) {
		this.accounts = accounts;
		this.failureHook = failureHook;
	}

	@Transactional
	public void attempt(long fromId, long toId, BigDecimal amount) {
		// Plain read-modify-write, no lock. If someone commits first, the UPDATE's
		// "where version = ?" matches 0 rows and the commit throws an optimistic-lock exception.
		// Load lowest id first: Hibernate flushes UPDATEs in load order, and the row locks are
		// taken at flush. Opposite order for A->B vs B->A would deadlock at commit, so the
		// lock-ordering rule applies here too, just implicitly.
		Account first = load(Math.min(fromId, toId));
		Account second = load(Math.max(fromId, toId));
		Account from = fromId < toId ? first : second;
		Account to = fromId < toId ? second : first;

		if (from.getBalance().compareTo(amount) < 0) {
			throw new InsufficientFundsException("balance too low on account " + fromId);
		}
		from.setBalance(from.getBalance().subtract(amount));
		failureHook.afterDebit();
		to.setBalance(to.getBalance().add(amount));
		// The conflict surfaces at flush/commit, i.e. AFTER this method returns,
		// from the transaction proxy, so the caller is the one that sees the exception.
	}

	private Account load(long id) {
		return accounts.findById(id).orElseThrow(() -> new IllegalArgumentException("unknown account"));
	}
}
