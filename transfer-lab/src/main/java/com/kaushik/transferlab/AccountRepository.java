package com.kaushik.transferlab;

import jakarta.persistence.LockModeType;
import java.math.BigDecimal;
import java.util.Collection;
import java.util.List;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface AccountRepository extends JpaRepository<Account, Long> {

	// PESSIMISTIC: SELECT ... FOR UPDATE. "order by id" makes every transaction lock
	// the lower id first, so A->B and B->A can't each hold one row and wait on the other.
	@Lock(LockModeType.PESSIMISTIC_WRITE)
	@Query("select a from Account a where a.id in :ids order by a.id")
	List<Account> findAllForUpdate(@Param("ids") Collection<Long> ids);

	// ATOMIC: check and write in ONE statement, so there's no gap between "check" and "act".
	// Returns rows updated: 0 means insufficient funds (or no such account).
	@Modifying
	@Query("update Account a set a.balance = a.balance - :amt where a.id = :id and a.balance >= :amt")
	int debit(@Param("id") long id, @Param("amt") BigDecimal amt);

	// Returns rows updated: 0 means no such account.
	@Modifying
	@Query("update Account a set a.balance = a.balance + :amt where a.id = :id")
	int credit(@Param("id") long id, @Param("amt") BigDecimal amt);
}
