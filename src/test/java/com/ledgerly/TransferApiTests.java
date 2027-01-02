package com.ledgerly;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.util.UUID;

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
import org.springframework.transaction.support.TransactionTemplate;

import com.jayway.jsonpath.JsonPath;
import com.ledgerly.TestUsers.TestUser;
import com.ledgerly.account.AccountRepository;
import com.ledgerly.account.AccountService;
import com.ledgerly.transfer.TransferCommand;
import com.ledgerly.transfer.TransferService;
import com.ledgerly.user.UserService;

/**
 * Item 7: a transfer is one debit + one credit, saved in one database transaction.
 * "me" owns every account in these tests; cross-user cases live in SecurityApiTests.
 */
@Import(TestcontainersConfiguration.class)
@SpringBootTest
@AutoConfigureMockMvc
class TransferApiTests {

	@Autowired
	MockMvc mvc;

	@Autowired
	JdbcTemplate jdbc;

	@Autowired
	AccountService accounts;

	@Autowired
	AccountRepository accountRepository;

	@Autowired
	TransferService transferService;

	@Autowired
	TransactionTemplate tx;

	@Autowired
	UserService users;

	TestUser me;

	@BeforeEach
	void logIn() {
		me = TestUsers.customer(users);
	}

	private UUID account(String currency) {
		return accounts.create(me.principal(), "Test", currency).getId();
	}

	private long balance(UUID account) {
		return accountRepository.balanceOf(account);
	}

	private ResultActions postTransfer(UUID from, UUID to, long amount, String currency) throws Exception {
		return mvc.perform(post("/api/transfers").with(me.login())
				.header("Idempotency-Key", UUID.randomUUID().toString())
				.contentType(MediaType.APPLICATION_JSON)
				.content("""
						{"fromAccountId":"%s","toAccountId":"%s","amount":%d,"currency":"%s"}
						""".formatted(from, to, amount, currency)));
	}

	@Test
	void transferMovesMoneyWithOneDebitAndOneCredit() throws Exception {
		UUID a = account("CAD");
		UUID b = account("CAD");
		TestFunding.fund(jdbc, a, 1000); // A starts with $10.00

		String body = postTransfer(a, b, 500, "CAD")
				.andExpect(status().isCreated())
				.andExpect(header().exists("Location"))
				.andExpect(jsonPath("$.amount").value(500))
				.andReturn().getResponse().getContentAsString();
		UUID transferId = UUID.fromString(JsonPath.read(body, "$.id"));

		assertThat(balance(a)).isEqualTo(500);
		assertThat(balance(b)).isEqualTo(500);

		// Double-entry: exactly two entries for this transfer, and they add up to 0.
		Integer count = jdbc.queryForObject("SELECT COUNT(*) FROM ledger_entries WHERE transfer_id = ?", Integer.class, transferId);
		Long sum = jdbc.queryForObject("SELECT SUM(amount) FROM ledger_entries WHERE transfer_id = ?", Long.class, transferId);
		assertThat(count).isEqualTo(2);
		assertThat(sum).isZero();

		mvc.perform(get("/api/transfers/{id}", transferId).with(me.login()))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.fromAccountId").value(a.toString()));
	}

	@Test
	void ifAnythingFailsAfterTheTransferNothingIsSaved() {
		UUID a = account("CAD");
		UUID b = account("CAD");
		TestFunding.fund(jdbc, a, 1000);

		// Run the transfer inside a transaction, then fail before commit
		// (this is exactly what happens in item 8 if saving the idempotency key fails).
		assertThatThrownBy(() -> tx.executeWithoutResult(status -> {
			transferService.transfer(new TransferCommand(a, b, 500, "CAD"));
			throw new IllegalStateException("simulated crash after the transfer was written");
		})).isInstanceOf(IllegalStateException.class);

		// All or nothing: no transfer row, no entries, balances untouched.
		Integer transfersForA = jdbc.queryForObject("SELECT COUNT(*) FROM transfers WHERE from_account_id = ?", Integer.class, a);
		assertThat(transfersForA).isZero();
		assertThat(balance(a)).isEqualTo(1000);
		assertThat(balance(b)).isZero();
	}

	@Test
	void notEnoughMoneyIsRejected() throws Exception {
		UUID a = account("CAD");
		UUID b = account("CAD");
		TestFunding.fund(jdbc, a, 300); // $3.00

		postTransfer(a, b, 500, "CAD") // tries to send $5.00
				.andExpect(status().is(422))
				.andExpect(jsonPath("$.detail").value(org.hamcrest.Matchers.containsString("Insufficient funds")));
		assertThat(balance(a)).isEqualTo(300);
		assertThat(balance(b)).isZero();
	}

	@Test
	void sendingTheExactBalanceIsAllowed() throws Exception {
		UUID a = account("CAD");
		UUID b = account("CAD");
		TestFunding.fund(jdbc, a, 500);

		postTransfer(a, b, 500, "CAD").andExpect(status().isCreated());
		assertThat(balance(a)).isZero();
		assertThat(balance(b)).isEqualTo(500);
	}

	@Test
	void currencyMustMatchBothAccounts() throws Exception {
		UUID cad = account("CAD");
		UUID usd = account("USD");

		postTransfer(cad, usd, 500, "CAD")
				.andExpect(status().is(422))
				.andExpect(jsonPath("$.detail").value(org.hamcrest.Matchers.containsString("must match both accounts")));
		assertThat(balance(cad)).isZero();
		assertThat(balance(usd)).isZero();
	}

	@Test
	void transferToSameAccountIsRejected() throws Exception {
		UUID a = account("CAD");
		postTransfer(a, a, 500, "CAD").andExpect(status().is(422));
	}

	@Test
	void unknownAccountReturns404() throws Exception {
		UUID a = account("CAD");
		postTransfer(a, UUID.randomUUID(), 500, "CAD").andExpect(status().isNotFound());
		postTransfer(UUID.randomUUID(), a, 500, "CAD").andExpect(status().isNotFound());
		assertThat(balance(a)).isZero();
	}

	@Test
	void zeroOrNegativeAmountIsRejectedWith400() throws Exception {
		UUID a = account("CAD");
		UUID b = account("CAD");
		postTransfer(a, b, 0, "CAD").andExpect(status().isBadRequest());
		postTransfer(a, b, -500, "CAD").andExpect(status().isBadRequest());
	}
}
