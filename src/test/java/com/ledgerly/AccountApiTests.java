package com.ledgerly;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.util.UUID;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.Import;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.web.servlet.MockMvc;

import com.jayway.jsonpath.JsonPath;

/**
 * Item 6: create an account and read its balance as the sum of its entries.
 * Goes through the real HTTP layer, security filters and a real Postgres.
 */
@Import(TestcontainersConfiguration.class)
@SpringBootTest
@AutoConfigureMockMvc
class AccountApiTests {

	@Autowired
	MockMvc mvc;

	@Autowired
	JdbcTemplate jdbc;

	private UUID createAccount(String name) throws Exception {
		String body = mvc.perform(post("/api/accounts")
				.contentType(MediaType.APPLICATION_JSON)
				.content("""
						{"name": "%s", "currency": "CAD"}
						""".formatted(name)))
				.andExpect(status().isCreated())
				.andReturn().getResponse().getContentAsString();
		return UUID.fromString(JsonPath.read(body, "$.id"));
	}

	@Test
	void createAccountReturns201WithIdAndLocation() throws Exception {
		mvc.perform(post("/api/accounts")
				.contentType(MediaType.APPLICATION_JSON)
				.content("""
						{"name": "Karthik", "currency": "CAD"}
						"""))
				.andExpect(status().isCreated())
				.andExpect(header().exists("Location"))
				.andExpect(jsonPath("$.id").isNotEmpty())
				.andExpect(jsonPath("$.name").value("Karthik"))
				.andExpect(jsonPath("$.currency").value("CAD"));
	}

	@Test
	void newAccountHasBalanceZero() throws Exception {
		UUID id = createAccount("New");
		mvc.perform(get("/api/accounts/{id}/balance", id))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.balance").value(0))
				.andExpect(jsonPath("$.currency").value("CAD"));
	}

	@Test
	void balanceIsTheSumOfLedgerEntries() throws Exception {
		UUID a = createAccount("A");
		UUID b = createAccount("B");

		// Until item 7 exists, write a transfer and its two entries straight into the database.
		UUID t = jdbc.queryForObject("""
				INSERT INTO transfers (from_account_id, to_account_id, amount, currency)
				VALUES (?, ?, 500, 'CAD') RETURNING id""", UUID.class, a, b);
		jdbc.update("INSERT INTO ledger_entries (account_id, transfer_id, amount) VALUES (?, ?, -500)", a, t);
		jdbc.update("INSERT INTO ledger_entries (account_id, transfer_id, amount) VALUES (?, ?, 500)", b, t);

		mvc.perform(get("/api/accounts/{id}/balance", a)).andExpect(jsonPath("$.balance").value(-500));
		mvc.perform(get("/api/accounts/{id}/balance", b)).andExpect(jsonPath("$.balance").value(500));
	}

	@Test
	void invalidCurrencyIsRejectedWith400() throws Exception {
		mvc.perform(post("/api/accounts")
				.contentType(MediaType.APPLICATION_JSON)
				.content("""
						{"name": "Bad", "currency": "dollars"}
						"""))
				.andExpect(status().isBadRequest());
	}

	@Test
	void unknownAccountReturns404() throws Exception {
		mvc.perform(get("/api/accounts/{id}/balance", UUID.randomUUID()))
				.andExpect(status().isNotFound());
	}

	@Test
	void pagesOutsideApiStillRequireLogin() throws Exception {
		mvc.perform(get("/some-page"))
				.andExpect(status().is3xxRedirection()); // sent to the login page
	}
}
