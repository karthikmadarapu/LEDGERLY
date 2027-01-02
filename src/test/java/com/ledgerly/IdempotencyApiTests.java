package com.ledgerly;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.util.UUID;
import java.util.concurrent.Callable;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.Import;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;

import com.jayway.jsonpath.JsonPath;
import com.ledgerly.TestUsers.TestUser;
import com.ledgerly.account.AccountRepository;
import com.ledgerly.account.AccountService;
import com.ledgerly.idempotency.IdempotentTransferService;
import com.ledgerly.transfer.TransferCommand;
import com.ledgerly.user.UserService;

/**
 * Item 8: the same Idempotency-Key never moves money twice.
 * Since V5 keys are per user: the same key string from two different users are two different keys.
 */
@Import(TestcontainersConfiguration.class)
@SpringBootTest
@AutoConfigureMockMvc
class IdempotencyApiTests {

	@Autowired
	MockMvc mvc;

	@Autowired
	JdbcTemplate jdbc;

	@Autowired
	AccountService accounts;

	@Autowired
	AccountRepository accountRepository;

	@Autowired
	IdempotentTransferService idempotentTransfers;

	@Autowired
	UserService users;

	TestUser me;

	@BeforeEach
	void logIn() {
		me = TestUsers.customer(users);
	}

	/** A CAD account owned by "owner" that starts with $10.00 (1000 cents). */
	private UUID account(TestUser owner) {
		UUID id = accounts.create(owner.principal(), "Test", "CAD").getId();
		TestFunding.fund(jdbc, id, 1000);
		return id;
	}

	private UUID account() {
		return account(me);
	}

	private long balance(UUID account) {
		return accountRepository.balanceOf(account);
	}

	private ResultActions postTransfer(TestUser as, String key, UUID from, UUID to, long amount) throws Exception {
		return mvc.perform(post("/api/transfers").with(as.login())
				.header("Idempotency-Key", key)
				.contentType(MediaType.APPLICATION_JSON)
				.content("""
						{"fromAccountId":"%s","toAccountId":"%s","amount":%d,"currency":"CAD"}
						""".formatted(from, to, amount)));
	}

	private ResultActions postTransfer(String key, UUID from, UUID to, long amount) throws Exception {
		return postTransfer(me, key, from, to, amount);
	}

	private int transfersFrom(UUID account) {
		return jdbc.queryForObject("SELECT COUNT(*) FROM transfers WHERE from_account_id = ?", Integer.class, account);
	}

	@Test
	void sameKeyTwiceMovesMoneyOnlyOnce() throws Exception {
		UUID a = account();
		UUID b = account();
		String key = UUID.randomUUID().toString();

		String first = postTransfer(key, a, b, 500)
				.andExpect(status().isCreated())
				.andExpect(header().string("Idempotent-Replayed", "false"))
				.andReturn().getResponse().getContentAsString();

		// The client's network dropped, so it retries with the SAME key and SAME body.
		String second = postTransfer(key, a, b, 500)
				.andExpect(status().isCreated())
				.andExpect(header().string("Idempotent-Replayed", "true"))
				.andReturn().getResponse().getContentAsString();

		// Same answer both times...
		assertThat((String) JsonPath.read(second, "$.id")).isEqualTo(JsonPath.read(first, "$.id"));
		// ...but the money moved once.
		assertThat(transfersFrom(a)).isEqualTo(1);
		assertThat(balance(a)).isEqualTo(500);  // 1000 - 500, once
		assertThat(balance(b)).isEqualTo(1500); // 1000 + 500, once
	}

	@Test
	void sameKeyWithDifferentBodyIsRejected() throws Exception {
		UUID a = account();
		UUID b = account();
		String key = UUID.randomUUID().toString();

		postTransfer(key, a, b, 500).andExpect(status().isCreated());
		postTransfer(key, a, b, 900)
				.andExpect(status().is(422))
				.andExpect(jsonPath("$.detail").value(org.hamcrest.Matchers.containsString("different request")));

		assertThat(transfersFrom(a)).isEqualTo(1);
		assertThat(balance(a)).isEqualTo(500); // still only the first transfer
	}

	@Test
	void differentKeysAreDifferentTransfers() throws Exception {
		UUID a = account();
		UUID b = account();
		postTransfer(UUID.randomUUID().toString(), a, b, 500).andExpect(status().isCreated());
		postTransfer(UUID.randomUUID().toString(), a, b, 500).andExpect(status().isCreated());
		assertThat(balance(a)).isZero(); // 1000 - 500 - 500
	}

	@Test
	void twoUsersCanUseTheSameKeyStringIndependently() throws Exception {
		TestUser other = TestUsers.customer(users);
		UUID mine = account(me);
		UUID theirs = account(other);
		UUID target = account(me);
		String sharedKey = "payment-1"; // both clients happen to pick the same key

		String first = postTransfer(me, sharedKey, mine, target, 100)
				.andExpect(status().isCreated())
				.andExpect(header().string("Idempotent-Replayed", "false"))
				.andReturn().getResponse().getContentAsString();
		String second = postTransfer(other, sharedKey, theirs, target, 200)
				.andExpect(status().isCreated())
				.andExpect(header().string("Idempotent-Replayed", "false")) // NOT treated as a retry
				.andReturn().getResponse().getContentAsString();

		assertThat((String) JsonPath.read(second, "$.id")).isNotEqualTo(JsonPath.read(first, "$.id"));
		assertThat(balance(mine)).isEqualTo(900);
		assertThat(balance(theirs)).isEqualTo(800);
	}

	@Test
	void missingIdempotencyKeyIsRejectedWith400() throws Exception {
		UUID a = account();
		UUID b = account();
		mvc.perform(post("/api/transfers").with(me.login())
				.contentType(MediaType.APPLICATION_JSON)
				.content("""
						{"fromAccountId":"%s","toAccountId":"%s","amount":500,"currency":"CAD"}
						""".formatted(a, b)))
				.andExpect(status().isBadRequest());
		assertThat(transfersFrom(a)).isZero();
	}

	@Test
	void twoIdenticalRequestsAtTheSameMomentMoveMoneyOnce() throws Exception {
		UUID a = account();
		UUID b = account();
		String key = UUID.randomUUID().toString();
		TransferCommand cmd = new TransferCommand(a, b, 500, "CAD");

		// Two threads wait at the gate, then fire the same request together.
		CountDownLatch gate = new CountDownLatch(1);
		Callable<UUID> request = () -> {
			gate.await();
			return idempotentTransfers.transfer(me.principal(), key, cmd).transfer().getId();
		};
		try (ExecutorService pool = Executors.newFixedThreadPool(2)) {
			Future<UUID> r1 = pool.submit(request);
			Future<UUID> r2 = pool.submit(request);
			gate.countDown();

			// Both get an answer, it's the same transfer, and money moved once.
			assertThat(r1.get()).isEqualTo(r2.get());
		}
		assertThat(transfersFrom(a)).isEqualTo(1);
		assertThat(balance(a)).isEqualTo(500);
		assertThat(balance(b)).isEqualTo(1500);
	}
}
