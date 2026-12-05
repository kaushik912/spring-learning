package com.kaushik.transferlab;

import java.math.BigDecimal;
import org.springframework.boot.CommandLineRunner;
import org.springframework.stereotype.Component;

@Component
public class SeedData implements CommandLineRunner {

	private final AccountRepository accounts;

	public SeedData(AccountRepository accounts) {
		this.accounts = accounts;
	}

	@Override
	public void run(String... args) {
		accounts.save(new Account(1L, "Alice", new BigDecimal("1000.00")));
		accounts.save(new Account(2L, "Bob", new BigDecimal("1000.00")));
	}
}
