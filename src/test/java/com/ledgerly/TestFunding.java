package com.ledgerly;

import java.util.UUID;

import org.springframework.jdbc.core.JdbcTemplate;

/**
 * Test-only: gives an account an opening balance.
 *
 * Transfers now refuse to overdraw, so a brand-new account (balance 0) can't send anything.
 * Until there is a real deposit feature, tests write a balanced "opening" transfer straight
 * into the database: a separate funding account goes -amount, the target goes +amount.
 * Double-entry still holds: the two entries add up to 0.
 *
 * Since V5 every account needs an owner, so funding accounts belong to one shared
 * "test-funding" user. Nobody can log in as it (its hash matches no password).
 */
final class TestFunding {

	private TestFunding() {
	}

	static void fund(JdbcTemplate jdbc, UUID account, long amount) {
		String currency = jdbc.queryForObject("SELECT currency FROM accounts WHERE id = ?", String.class, account);
		UUID source = jdbc.queryForObject(
				"INSERT INTO accounts (name, currency, owner_id) VALUES ('Test funding', ?, ?) RETURNING id",
				UUID.class, currency, fundingUser(jdbc));
		UUID transfer = jdbc.queryForObject("""
				INSERT INTO transfers (from_account_id, to_account_id, amount, currency)
				VALUES (?, ?, ?, ?) RETURNING id""", UUID.class, source, account, amount, currency);
		jdbc.update("INSERT INTO ledger_entries (account_id, transfer_id, amount) VALUES (?, ?, ?), (?, ?, ?)",
				source, transfer, -amount, account, transfer, amount);
	}

	private static UUID fundingUser(JdbcTemplate jdbc) {
		jdbc.update("""
				INSERT INTO users (username, password_hash, role)
				VALUES ('test-funding', 'no-login', 'CUSTOMER')
				ON CONFLICT (username) DO NOTHING""");
		return jdbc.queryForObject("SELECT id FROM users WHERE username = 'test-funding'", UUID.class);
	}
}
