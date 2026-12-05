package com.kaushik.transferlab;

import org.springframework.stereotype.Component;

/**
 * Test seam: called after the debit, before the credit. No-op in production.
 * Rollback tests flip it on to prove the debit is undone.
 */
@Component
public class FailureHook {

	private volatile boolean failAfterDebit;

	public void setFailAfterDebit(boolean failAfterDebit) {
		this.failAfterDebit = failAfterDebit;
	}

	public void afterDebit() {
		if (failAfterDebit) {
			throw new IllegalStateException("simulated failure after debit");
		}
	}
}
