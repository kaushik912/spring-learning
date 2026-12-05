package com.kaushik.transferlab;

import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Version;
import java.math.BigDecimal;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

@Entity
@Getter
@Setter
@NoArgsConstructor
public class Account {

	@Id
	private Long id;

	private String ownerName;

	private BigDecimal balance;

	// Used by OPTIMISTIC: Hibernate adds "where version = ?" to updates and bumps it.
	@Version
	private long version;

	public Account(Long id, String ownerName, BigDecimal balance) {
		this.id = id;
		this.ownerName = ownerName;
		this.balance = balance;
	}
}
