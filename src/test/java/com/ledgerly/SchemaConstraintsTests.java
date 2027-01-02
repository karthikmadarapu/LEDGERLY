package com.ledgerly;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.util.UUID;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.jdbc.core.JdbcTemplate;

/**
 * Proves the database itself rejects bad data, no matter what the Java code does.
 */
@Import(TestcontainersConfiguration.class)
@SpringBootTest
class SchemaConstraintsTests {

	@Autowired
	JdbcTemplate jdbc;

	private UUID user(String username) {
		return jdbc.queryForObject(
				"INSERT INTO users (username, password_hash, role) VALUES (?, 'hash', 'CUSTOMER') RETURNING id",
				UUID.class, username);
	}

	private UUID user() {
		return user("schema-" + UUID.randomUUID().toString().substring(0, 8));
	}

	private UUID account(String name) {
		return jdbc.queryForObject(
				"INSERT INTO accounts (name, currency, owner_id) VALUES (?, 'CAD', ?) RETURNING id",
				UUID.class, name, user());
	}

	private UUID transfer(UUID from, UUID to, long amount) {
		return jdbc.queryForObject(
				"INSERT INTO transfers (from_account_id, to_account_id, amount, currency) VALUES (?, ?, ?, 'CAD') RETURNING id",
				UUID.class, from, to, amount);
	}

	@Test
	void validTransferWithTwoEntriesBalancesToZero() {
		UUID a = account("A");
		UUID b = account("B");
		UUID t = transfer(a, b, 500);
		jdbc.update("INSERT INTO ledger_entries (account_id, transfer_id, amount) VALUES (?, ?, ?)", a, t, -500);
		jdbc.update("INSERT INTO ledger_entries (account_id, transfer_id, amount) VALUES (?, ?, ?)", b, t, 500);

		Long sum = jdbc.queryForObject("SELECT SUM(amount) FROM ledger_entries WHERE transfer_id = ?", Long.class, t);
		Long balanceB = jdbc.queryForObject("SELECT SUM(amount) FROM ledger_entries WHERE account_id = ?", Long.class, b);
		assertThat(sum).isZero();
		assertThat(balanceB).isEqualTo(500);
	}

	@Test
	void transferWithNegativeAmountIsRejected() {
		UUID a = account("A");
		UUID b = account("B");
		assertThatThrownBy(() -> transfer(a, b, -5))
				.isInstanceOf(DataIntegrityViolationException.class)
				.hasMessageContaining("transfers_amount_positive");
	}

	@Test
	void transferToSameAccountIsRejected() {
		UUID a = account("A");
		assertThatThrownBy(() -> transfer(a, a, 500))
				.isInstanceOf(DataIntegrityViolationException.class)
				.hasMessageContaining("transfers_different_accounts");
	}

	@Test
	void ledgerEntryWithZeroAmountIsRejected() {
		UUID a = account("A");
		UUID b = account("B");
		UUID t = transfer(a, b, 500);
		assertThatThrownBy(() -> jdbc.update(
				"INSERT INTO ledger_entries (account_id, transfer_id, amount) VALUES (?, ?, 0)", a, t))
				.isInstanceOf(DataIntegrityViolationException.class)
				.hasMessageContaining("ledger_entries_amount_not_zero");
	}

	@Test
	void sameIdempotencyKeyTwiceForTheSameUserIsRejected() {
		UUID a = account("A");
		UUID b = account("B");
		UUID t = transfer(a, b, 500);
		UUID u = user();
		String key = "key-" + UUID.randomUUID();
		String insert = "INSERT INTO idempotency_keys (user_id, idempotency_key, request_hash, transfer_id) VALUES (?, ?, 'hash', ?)";
		jdbc.update(insert, u, key, t);
		assertThatThrownBy(() -> jdbc.update(insert, u, key, t))
				.isInstanceOf(DuplicateKeyException.class);
	}

	// ---------------------------------------------------------------- V5: users and ownership

	@Test
	void duplicateUsernameIsRejected() {
		String name = "dup-" + UUID.randomUUID().toString().substring(0, 8);
		user(name);
		assertThatThrownBy(() -> user(name))
				.isInstanceOf(DuplicateKeyException.class)
				.hasMessageContaining("users_username_unique");
	}

	@Test
	void uppercaseUsernameIsRejected() {
		assertThatThrownBy(() -> user("Karthik-" + UUID.randomUUID().toString().substring(0, 8)))
				.isInstanceOf(DataIntegrityViolationException.class)
				.hasMessageContaining("users_username_lowercase");
	}

	@Test
	void unknownRoleIsRejected() {
		assertThatThrownBy(() -> jdbc.update(
				"INSERT INTO users (username, password_hash, role) VALUES (?, 'hash', 'BOSS')",
				"boss-" + UUID.randomUUID().toString().substring(0, 8)))
				.isInstanceOf(DataIntegrityViolationException.class)
				.hasMessageContaining("users_role_valid");
	}

	@Test
	void accountWithoutOwnerIsRejected() {
		assertThatThrownBy(() -> jdbc.update("INSERT INTO accounts (name, currency) VALUES ('Orphan', 'CAD')"))
				.isInstanceOf(DataIntegrityViolationException.class)
				.hasMessageContaining("owner_id");
	}
}
