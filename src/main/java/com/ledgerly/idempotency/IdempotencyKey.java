package com.ledgerly.idempotency;

import java.time.Instant;
import java.util.UUID;

import org.springframework.data.domain.Persistable;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.PostLoad;
import jakarta.persistence.PostPersist;
import jakarta.persistence.Table;
import jakarta.persistence.Transient;

/**
 * One row of "idempotency_keys" (V4): "the request with this key already created that transfer".
 *
 * Why Persistable: the id (the key) is set by us, not generated. Without this, Spring's save()
 * would see a non-null id, assume the row already exists and try to UPDATE/merge it.
 * With isNew() = true, save() always does a plain INSERT, so a duplicate key FAILS as it should.
 */
@Entity
@Table(name = "idempotency_keys")
public class IdempotencyKey implements Persistable<String> {

	@Id
	@Column(name = "idempotency_key")
	private String key;

	@Column(name = "request_hash", nullable = false)
	private String requestHash;

	@Column(name = "transfer_id", nullable = false)
	private UUID transferId;

	@Column(name = "created_at", nullable = false)
	private Instant createdAt;

	@Transient
	private boolean isNew = true;

	protected IdempotencyKey() {
	}

	public IdempotencyKey(String key, String requestHash, UUID transferId) {
		this.key = key;
		this.requestHash = requestHash;
		this.transferId = transferId;
		this.createdAt = Instant.now();
	}

	@PostLoad
	@PostPersist
	void markNotNew() {
		this.isNew = false;
	}

	@Override
	public String getId() {
		return key;
	}

	@Override
	public boolean isNew() {
		return isNew;
	}

	public String getRequestHash() {
		return requestHash;
	}

	public UUID getTransferId() {
		return transferId;
	}
}
