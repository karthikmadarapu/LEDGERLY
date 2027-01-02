package com.ledgerly.account;

import java.time.Instant;
import java.util.UUID;

import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.type.SqlTypes;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

/**
 * One row of the "accounts" table (created by V1__create_accounts.sql).
 * There is no balance field on purpose: the balance is the SUM of ledger entries.
 */
@Entity
@Table(name = "accounts")
public class Account {

	@Id
	@GeneratedValue(strategy = GenerationType.UUID) // the app generates the UUID
	private UUID id;

	@Column(nullable = false, length = 100)
	private String name;

	@JdbcTypeCode(SqlTypes.CHAR) // matches CHAR(3) in the table, not VARCHAR
	@Column(nullable = false, length = 3)
	private String currency;

	@Column(name = "created_at", nullable = false, updatable = false)
	private Instant createdAt;

	/** The user this account belongs to (V5). Set once at creation, never changed. */
	@Column(name = "owner_id", nullable = false, updatable = false)
	private UUID ownerId;

	/** Required by JPA. Not for our own code. */
	protected Account() {
	}

	public Account(String name, String currency, UUID ownerId) {
		this.name = name;
		this.currency = currency;
		this.ownerId = ownerId;
		this.createdAt = Instant.now();
	}

	public UUID getId() {
		return id;
	}

	public UUID getOwnerId() {
		return ownerId;
	}

	public boolean isOwnedBy(UUID userId) {
		return ownerId.equals(userId);
	}

	public String getName() {
		return name;
	}

	public String getCurrency() {
		return currency;
	}

	public Instant getCreatedAt() {
		return createdAt;
	}
}
