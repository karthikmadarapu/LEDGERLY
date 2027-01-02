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
import java.util.function.Function;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;
import org.springframework.jdbc.core.JdbcTemplate;

import com.ledgerly.TestUsers.TestUser;
import com.ledgerly.account.AccountRepository;
import com.ledgerly.account.AccountService;
import com.ledgerly.idempotency.IdempotentTransferService;
import com.ledgerly.transfer.InsufficientFundsException;
import com.ledgerly.transfer.TransferCommand;
import com.ledgerly.transfer.TransferService;
import com.ledgerly.user.UserService;

/**
 * Week 2: many transfers at the SAME moment.
 * Problem A: two transfers must not both spend the same money (race condition).
 * Problem B: A->B and B->A at the same time must not deadlock.
 *
 * Rules these tests follow (otherwise they prove nothing):
 * - real Postgres (Testcontainers), because in-memory databases lock differently;
 * - a start gate (CountDownLatch), so all threads really overlap instead of starting one by one;
 * - NO @Transactional on the test: each transfer runs in its own transaction, like a real request.
 *
 * Connection pool: Hikari's default is 10 connections, so with 100 threads at most
 * 10 transfers are inside the database at once and the rest wait for a free connection.
 * That's normal: the locks are still contested by 10 transactions at a time.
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

	@Autowired
	IdempotentTransferService idempotentTransfers;

	@Autowired
	AccountRepository accountRepository;

	@Autowired
	UserService users;

	/** Owns every account in these tests, so it's allowed to send in both directions. */
	TestUser owner;

	@BeforeEach
	void createOwner() {
		owner = TestUsers.customer(users);
	}

	private UUID account(long openingBalance) {
		UUID id = accounts.create(owner.principal(), "Test", "CAD").getId();
		if (openingBalance > 0) {
			TestFunding.fund(jdbc, id, openingBalance);
		}
		return id;
	}

	/** Runs all transfers at exactly the same moment, straight through TransferService. */
	private List<Outcome> runAtOnce(List<TransferCommand> commands) throws InterruptedException {
		return runAtOnce(commands, transfers::transfer);
	}

	/**
	 * Runs all transfers through IdempotentTransferService, each with its own key:
	 * the same path a real POST /api/transfers request takes.
	 */
	private List<Outcome> runAtOnceLikeRealRequests(List<TransferCommand> commands) throws InterruptedException {
		return runAtOnce(commands,
				cmd -> idempotentTransfers.transfer(owner.principal(), UUID.randomUUID().toString(), cmd));
	}

	/** Runs all tasks at exactly the same moment and returns what each one did. */
	private List<Outcome> runAtOnce(List<TransferCommand> commands, Function<TransferCommand, ?> send)
			throws InterruptedException {
		CountDownLatch gate = new CountDownLatch(1);
		List<Future<?>> futures = new ArrayList<>();
		try (ExecutorService pool = Executors.newFixedThreadPool(commands.size())) {
			for (TransferCommand cmd : commands) {
				Callable<Object> task = () -> {
					gate.await(); // every thread waits here until the gate opens
					return send.apply(cmd);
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

	private static List<TransferCommand> times(int n, TransferCommand cmd) {
		List<TransferCommand> list = new ArrayList<>();
		for (int i = 0; i < n; i++) {
			list.add(cmd);
		}
		return list;
	}

	/**
	 * The checks that must hold after ANY burst of transfers:
	 * - none of the test's accounts went negative;
	 * - every transfer has exactly 2 entries that sum to 0 (double-entry);
	 * - all entries in the whole ledger sum to 0 (no money created or destroyed).
	 */
	private void assertLedgerIsConsistent(UUID... testAccounts) {
		for (UUID id : testAccounts) {
			assertThat(accountRepository.balanceOf(id)).as("balance of %s", id).isNotNegative();
		}
		Integer unbalancedTransfers = jdbc.queryForObject("""
				SELECT COUNT(*) FROM (
				    SELECT transfer_id FROM ledger_entries
				    GROUP BY transfer_id
				    HAVING COUNT(*) <> 2 OR SUM(amount) <> 0
				) broken""", Integer.class);
		assertThat(unbalancedTransfers).as("transfers without exactly 2 entries summing to 0").isZero();
		Long wholeLedger = jdbc.queryForObject("SELECT COALESCE(SUM(amount), 0) FROM ledger_entries", Long.class);
		assertThat(wholeLedger).as("sum of every entry in the ledger").isZero();
	}

	// ---------------------------------------------------------------- item 2: the 100-transfer tests

	@Test
	void hundredTransfersAtOnceRunOutOfMoneyExactly() throws Exception {
		UUID a = account(1000); // $10.00
		UUID b = account(0);

		// 100 x $0.50 = $50.00 requested, but A only has $10.00.
		List<Outcome> outcomes = runAtOnceLikeRealRequests(times(100, new TransferCommand(a, b, 50, "CAD")));

		// 1000 / 50 = exactly 20 can succeed; the other 80 must be refused, not overdraw.
		assertThat(outcomes).filteredOn(o -> o == Outcome.OK).hasSize(20);
		assertThat(outcomes).filteredOn(o -> o == Outcome.INSUFFICIENT_FUNDS).hasSize(80);
		assertThat(outcomes).doesNotContain(Outcome.OTHER_ERROR);
		assertThat(accountRepository.balanceOf(a)).isZero();
		assertThat(accountRepository.balanceOf(b)).isEqualTo(1000);
		Integer transfersFromA = jdbc.queryForObject(
				"SELECT COUNT(*) FROM transfers WHERE from_account_id = ?", Integer.class, a);
		assertThat(transfersFromA).isEqualTo(20);
		assertLedgerIsConsistent(a, b);
	}

	@Test
	void hundredTransfersInOppositeDirectionsAtOnceDoNotDeadlock() throws Exception {
		UUID a = account(100_000); // $1,000.00
		UUID b = account(100_000);
		List<TransferCommand> crossing = new ArrayList<>();
		for (int i = 0; i < 100; i++) {
			// 50 go A -> B, 50 go B -> A, all released at the same moment
			crossing.add(i % 2 == 0
					? new TransferCommand(a, b, 100, "CAD")
					: new TransferCommand(b, a, 100, "CAD"));
		}

		List<Outcome> outcomes = runAtOnceLikeRealRequests(crossing);

		// All 100 must succeed. Wrong lock ordering would show up here as OTHER_ERROR (deadlock).
		assertThat(outcomes).hasSize(100).containsOnly(Outcome.OK);
		// 50 x $1.00 each way: both end where they started.
		assertThat(accountRepository.balanceOf(a)).isEqualTo(100_000);
		assertThat(accountRepository.balanceOf(b)).isEqualTo(100_000);
		assertLedgerIsConsistent(a, b);
	}

	// ---------------------------------------------------------------- smaller versions (item 1)

	@Test
	void twoTransfersOf800FromABalanceOf1000_onlyOneSucceeds() throws Exception {
		UUID a = account(1000); // $10.00
		UUID b = account(0);
		TransferCommand send800 = new TransferCommand(a, b, 800, "CAD");

		List<Outcome> outcomes = runAtOnce(List.of(send800, send800));

		assertThat(outcomes).containsExactlyInAnyOrder(Outcome.OK, Outcome.INSUFFICIENT_FUNDS);
		assertThat(accountRepository.balanceOf(a)).isEqualTo(200); // never -600
		assertThat(accountRepository.balanceOf(b)).isEqualTo(800);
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
		assertThat(accountRepository.balanceOf(a)).isZero();
		assertThat(accountRepository.balanceOf(b)).isEqualTo(1000);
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
		assertThat(accountRepository.balanceOf(a)).isEqualTo(100_000);
		assertThat(accountRepository.balanceOf(b)).isEqualTo(100_000);
	}
}
