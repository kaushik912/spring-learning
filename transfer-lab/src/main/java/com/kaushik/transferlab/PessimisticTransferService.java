package com.kaushik.transferlab;

import java.math.BigDecimal;
import java.util.List;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service("PESSIMISTIC")
public class PessimisticTransferService implements TransferService {

	private final AccountRepository accounts;
	private final FailureHook failureHook;

	public PessimisticTransferService(AccountRepository accounts, FailureHook failureHook) {
		this.accounts = accounts;
		this.failureHook = failureHook;
	}

	@Override
	@Transactional
	public void transfer(long fromId, long toId, BigDecimal amount) {
		// Lock both rows, lowest id first (see repository). Others block here until we commit.
		List<Account> locked = accounts.findAllForUpdate(List.of(fromId, toId));
		if (locked.size() != 2) {
			throw new IllegalArgumentException("unknown account");
		}
		Account from = locked.stream().filter(a -> a.getId() == fromId).findFirst().orElseThrow();
		Account to = locked.stream().filter(a -> a.getId() == toId).findFirst().orElseThrow();

		// Check only AFTER locking: the balance can't change under us now.
		if (from.getBalance().compareTo(amount) < 0) {
			throw new InsufficientFundsException("balance too low on account " + fromId);
		}
		from.setBalance(from.getBalance().subtract(amount));
		failureHook.afterDebit();
		to.setBalance(to.getBalance().add(amount));
		// No save(): managed entities are flushed at commit.
	}
}
