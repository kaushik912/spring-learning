package com.kaushik.transferlab;

import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Qualifier;

class AtomicTransferTest extends AbstractTransferTest {

	@Autowired
	@Qualifier("ATOMIC")
	TransferService service;

	@Override
	protected TransferService service() {
		return service;
	}
}
