package com.ledgerly;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.Callable;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;
import org.springframework.jdbc.core.JdbcTemplate;

import com.ledgerly.account.AccountService;
import com.ledgerly.transfer.InsufficientFundsException;
import com.ledgerly.transfer.TransferCommand;
import com.ledgerly.transfer.TransferService;

/**
 * Week 2: many transfers at the SAME moment.
 * Problem A: two transfers must not both spend the same money (race condition).
 * Problem B: A->B and B->A at the same time must not deadlock.
 */
@Import(TestcontainersConfiguration.class)
@SpringBootTest
class TransferConcurrencyTests {

	@Autowired
	TransferService transfers;

	@Autowired
	AccountService accounts;

	@Autowired
	JdbcTemplate jdbc;

	private UUID account(long openingBalance) {
		UUID id = accounts.create("Test", "CAD").getId();
		if (openingBalance > 0) {
			TestFunding.fund(jdbc, id, openingBalance);
		}
		return id;
	}

	/** Runs all tasks at exactly the same moment and returns what each one did. */
	private List<Outcome> runAtOnce(List<TransferCommand> commands) throws InterruptedException {
		CountDownLatch gate = new CountDownLatch(1);
		List<Future<?>> futures = new ArrayList<>();
		try (ExecutorService pool = Executors.newFixedThreadPool(commands.size())) {
			for (TransferCommand cmd : commands) {
				Callable<Object> task = () -> {
					gate.await();
					return transfers.transfer(cmd);
				};
				futures.add(pool.submit(task));
			}
			gate.countDown(); // everyone go!
			List<Outcome> outcomes = new ArrayList<>();
			for (Future<?> f : futures) {
				try {
					f.get();
					outcomes.add(Outcome.OK);
				}
				catch (ExecutionException e) {
					outcomes.add(e.getCause() instanceof InsufficientFundsException
							? Outcome.INSUFFICIENT_FUNDS
							: Outcome.OTHER_ERROR); // e.g. a deadlock killed by Postgres
				}
			}
			return outcomes;
		}
	}

	enum Outcome {
		OK, INSUFFICIENT_FUNDS, OTHER_ERROR
	}

	@Test
	void twoTransfersOf800FromABalanceOf1000_onlyOneSucceeds() throws Exception {
		UUID a = account(1000); // $10.00
		UUID b = account(0);
		TransferCommand send800 = new TransferCommand(a, b, 800, "CAD");

		List<Outcome> outcomes = runAtOnce(List.of(send800, send800));

		assertThat(outcomes).containsExactlyInAnyOrder(Outcome.OK, Outcome.INSUFFICIENT_FUNDS);
		assertThat(accounts.balance(a)).isEqualTo(200); // never -600
		assertThat(accounts.balance(b)).isEqualTo(800);
	}

	@Test
	void tenTransfersAtOnceNeverOverdraw() throws Exception {
		UUID a = account(1000);
		UUID b = account(0);
		List<TransferCommand> tenTimes200 = new ArrayList<>();
		for (int i = 0; i < 10; i++) {
			tenTimes200.add(new TransferCommand(a, b, 200, "CAD"));
		}

		List<Outcome> outcomes = runAtOnce(tenTimes200);

		// 1000 / 200 = exactly 5 can succeed. The other 5 must be refused, not overdraw.
		assertThat(outcomes).filteredOn(o -> o == Outcome.OK).hasSize(5);
		assertThat(outcomes).filteredOn(o -> o == Outcome.INSUFFICIENT_FUNDS).hasSize(5);
		assertThat(accounts.balance(a)).isZero();
		assertThat(accounts.balance(b)).isEqualTo(1000);
	}

	@Test
	void transfersInOppositeDirectionsAtOnceDoNotDeadlock() throws Exception {
		UUID a = account(100_000);
		UUID b = account(100_000);
		List<TransferCommand> crossing = new ArrayList<>();
		for (int i = 0; i < 20; i++) {
			// half go A -> B, half go B -> A, all at the same moment
			crossing.add(i % 2 == 0
					? new TransferCommand(a, b, 100, "CAD")
					: new TransferCommand(b, a, 100, "CAD"));
		}

		List<Outcome> outcomes = runAtOnce(crossing);

		// Every single one must succeed. A deadlock would show up as OTHER_ERROR.
		assertThat(outcomes).containsOnly(Outcome.OK);
		// 10 each way of the same amount: both balances end where they started.
		assertThat(accounts.balance(a)).isEqualTo(100_000);
		assertThat(accounts.balance(b)).isEqualTo(100_000);
	}
}
