package com.kaushik.transferlab;

import java.math.BigDecimal;
import java.util.Map;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

@RestController
public class TransferController {

	public enum Strategy { PESSIMISTIC, OPTIMISTIC, ATOMIC }

	private final Map<String, TransferService> services;

	// Spring injects all TransferService beans keyed by bean name.
	public TransferController(Map<String, TransferService> services) {
		this.services = services;
	}

	@PostMapping("/transfer")
	public String transfer(@RequestParam Strategy strategy, @RequestParam long from,
			@RequestParam long to, @RequestParam BigDecimal amount) {
		TransferService service = services.get(strategy.name());
		service.transfer(from, to, amount);
		return "OK " + strategy;
	}
}
