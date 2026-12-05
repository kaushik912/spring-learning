package com.kaushik.transferlab;

import java.math.BigDecimal;

public interface TransferService {

	void transfer(long fromId, long toId, BigDecimal amount);
}
