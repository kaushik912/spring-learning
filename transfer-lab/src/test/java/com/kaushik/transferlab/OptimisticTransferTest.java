package com.kaushik.transferlab;

import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Qualifier;

class OptimisticTransferTest extends AbstractTransferTest {

	@Autowired
	@Qualifier("OPTIMISTIC")
	TransferService service;

	@Override
	protected TransferService service() {
		return service;
	}
}
