package com.kaushik.transferlab;

import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Qualifier;

class PessimisticTransferTest extends AbstractTransferTest {

	@Autowired
	@Qualifier("PESSIMISTIC")
	TransferService service;

	@Override
	protected TransferService service() {
		return service;
	}
}
