package com.ledgerly;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.httpBasic;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.util.UUID;

import org.hamcrest.Matchers;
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
import org.springframework.test.web.servlet.request.RequestPostProcessor;

import com.jayway.jsonpath.JsonPath;
import com.ledgerly.TestUsers.TestUser;
import com.ledgerly.account.AccountRepository;
import com.ledgerly.account.AccountService;
import com.ledgerly.user.UserService;

/**
 * Item 3: login with customer and admin roles; customers can only send from their own accounts.
 *
 * The admin is NOT created by the test: AdminBootstrap creates it at startup from these
 * properties, exactly like LEDGERLY_ADMIN_USERNAME / LEDGERLY_ADMIN_PASSWORD on Render.
 */
@Import(TestcontainersConfiguration.class)
@SpringBootTest(properties = {
		"ledgerly.admin.username=test-admin",
		"ledgerly.admin.password=admin-password-123" })
@AutoConfigureMockMvc
class SecurityApiTests {

	static final RequestPostProcessor ADMIN = httpBasic("test-admin", "admin-password-123");

	@Autowired
	MockMvc mvc;

	@Autowired
	JdbcTemplate jdbc;

	@Autowired
	UserService users;

	@Autowired
	AccountService accounts;

	@Autowired
	AccountRepository accountRepository;

	TestUser alice; // the victim
	TestUser mallory; // the attacker
	UUID aliceAccount;
	UUID malloryAccount;

	@BeforeEach
	void setUp() {
		alice = TestUsers.customer(users);
		mallory = TestUsers.customer(users);
		aliceAccount = accounts.create(alice.principal(), "Alice savings", "CAD").getId();
		malloryAccount = accounts.create(mallory.principal(), "Mallory", "CAD").getId();
		TestFunding.fund(jdbc, aliceAccount, 1000); // Alice has $10.00
	}

	private static String uniqueName(String prefix) {
		return prefix + "-" + UUID.randomUUID().toString().substring(0, 8);
	}

	private ResultActions register(String username, String password) throws Exception {
		return mvc.perform(post("/api/auth/register")
				.contentType(MediaType.APPLICATION_JSON)
				.content("""
						{"username":"%s","password":"%s"}
						""".formatted(username, password)));
	}

	private ResultActions sendAs(RequestPostProcessor login, String key, UUID from, UUID to, long amount)
			throws Exception {
		return mvc.perform(post("/api/transfers").with(login)
				.header("Idempotency-Key", key)
				.contentType(MediaType.APPLICATION_JSON)
				.content("""
						{"fromAccountId":"%s","toAccountId":"%s","amount":%d,"currency":"CAD"}
						""".formatted(from, to, amount)));
	}

	// ---------------------------------------------------------------- authentication: who are you? (401)

	@Test
	void noLoginIsRejectedWith401() throws Exception {
		mvc.perform(get("/api/accounts")).andExpect(status().isUnauthorized());
	}

	@Test
	void wrongPasswordIsRejectedWith401() throws Exception {
		mvc.perform(get("/api/accounts").with(httpBasic(alice.username(), "wrong-password")))
				.andExpect(status().isUnauthorized());
	}

	@Test
	void healthCheckIsPublic() throws Exception {
		mvc.perform(get("/actuator/health")).andExpect(status().isOk());
	}

	// ---------------------------------------------------------------- register

	@Test
	void registerCreatesACustomerWhoCanLogIn() throws Exception {
		String name = uniqueName("newbie");
		register(name, "a-good-password")
				.andExpect(status().isCreated())
				.andExpect(jsonPath("$.username").value(name))
				.andExpect(jsonPath("$.role").value("CUSTOMER"))
				.andExpect(jsonPath("$.password").doesNotExist());

		mvc.perform(get("/api/accounts").with(httpBasic(name, "a-good-password")))
				.andExpect(status().isOk());
	}

	@Test
	void theRequestBodyCannotMakeSomeoneAnAdmin() throws Exception {
		mvc.perform(post("/api/auth/register")
				.contentType(MediaType.APPLICATION_JSON)
				.content("""
						{"username":"%s","password":"a-good-password","role":"ADMIN"}
						""".formatted(uniqueName("sneaky"))))
				.andExpect(status().isCreated())
				.andExpect(jsonPath("$.role").value("CUSTOMER"));
	}

	@Test
	void takenUsernameIsRejectedWith409EvenWithDifferentCase() throws Exception {
		String name = uniqueName("karthik");
		register(name, "a-good-password").andExpect(status().isCreated());
		register(name, "another-password").andExpect(status().isConflict());
		register(name.toUpperCase(), "another-password").andExpect(status().isConflict());
	}

	@Test
	void shortPasswordIsRejectedWith400() throws Exception {
		register(uniqueName("shorty"), "12345").andExpect(status().isBadRequest());
	}

	// ---------------------------------------------------------------- authorization: customers (403)

	@Test
	void customerCannotSendFromSomeoneElsesAccount() throws Exception {
		String key = UUID.randomUUID().toString();

		// Mallory is logged in as herself, but names Alice's account as the sender.
		sendAs(mallory.login(), key, aliceAccount, malloryAccount, 500)
				.andExpect(status().isForbidden())
				.andExpect(jsonPath("$.detail").value(Matchers.containsString("don't have access")));

		// Nothing happened: no transfer, no idempotency key, no money moved.
		Integer transfersFromAlice = jdbc.queryForObject(
				"SELECT COUNT(*) FROM transfers WHERE from_account_id = ?", Integer.class, aliceAccount);
		Integer keysSaved = jdbc.queryForObject(
				"SELECT COUNT(*) FROM idempotency_keys WHERE idempotency_key = ?", Integer.class, key);
		assertThat(transfersFromAlice).isZero();
		assertThat(keysSaved).isZero();
		assertThat(accountRepository.balanceOf(aliceAccount)).isEqualTo(1000);
		assertThat(accountRepository.balanceOf(malloryAccount)).isZero();
	}

	@Test
	void ownerCanSendFromTheirOwnAccount() throws Exception {
		sendAs(alice.login(), UUID.randomUUID().toString(), aliceAccount, malloryAccount, 500)
				.andExpect(status().isCreated());
		assertThat(accountRepository.balanceOf(aliceAccount)).isEqualTo(500);
		assertThat(accountRepository.balanceOf(malloryAccount)).isEqualTo(500);
	}

	@Test
	void customerCannotReadSomeoneElsesAccountBalanceOrTransfer() throws Exception {
		String body = sendAs(alice.login(), UUID.randomUUID().toString(), aliceAccount,
				accounts.create(alice.principal(), "Alice checking", "CAD").getId(), 100)
				.andExpect(status().isCreated())
				.andReturn().getResponse().getContentAsString();
		String aliceTransfer = JsonPath.read(body, "$.id");

		mvc.perform(get("/api/accounts/{id}", aliceAccount).with(mallory.login())).andExpect(status().isForbidden());
		mvc.perform(get("/api/accounts/{id}/balance", aliceAccount).with(mallory.login())).andExpect(status().isForbidden());
		mvc.perform(get("/api/transfers/{id}", aliceTransfer).with(mallory.login())).andExpect(status().isForbidden());
		// ...while Alice herself can:
		mvc.perform(get("/api/transfers/{id}", aliceTransfer).with(alice.login())).andExpect(status().isOk());
	}

	@Test
	void customerListSeesOnlyTheirOwnAccounts() throws Exception {
		mvc.perform(get("/api/accounts").with(mallory.login()))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.length()").value(1))
				.andExpect(jsonPath("$[0].id").value(malloryAccount.toString()));
	}

	@Test
	void customerCannotUseAdminEndpoints() throws Exception {
		mvc.perform(get("/api/admin/anything").with(mallory.login())).andExpect(status().isForbidden());
	}

	// ---------------------------------------------------------------- admin

	@Test
	void adminCreatedFromEnvironmentCanReadEveryAccount() throws Exception {
		mvc.perform(get("/api/accounts/{id}", aliceAccount).with(ADMIN)).andExpect(status().isOk());
		mvc.perform(get("/api/accounts/{id}/balance", aliceAccount).with(ADMIN))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.balance").value(1000));
		mvc.perform(get("/api/accounts").with(ADMIN))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$[*].id").value(Matchers.hasItems(aliceAccount.toString(), malloryAccount.toString())));
	}

	@Test
	void adminCannotSendFromACustomersAccount() throws Exception {
		sendAs(ADMIN, UUID.randomUUID().toString(), aliceAccount, malloryAccount, 500)
				.andExpect(status().isForbidden());
		assertThat(accountRepository.balanceOf(aliceAccount)).isEqualTo(1000);
	}

	@Test
	void adminPassesTheAdminOnlyGuard() throws Exception {
		// The path doesn't exist yet (reversals come in item 4), so an admin gets 404, not 403:
		// proof that the guard lets admins through and only blocks everyone else.
		mvc.perform(get("/api/admin/anything").with(ADMIN)).andExpect(status().isNotFound());
	}
}
