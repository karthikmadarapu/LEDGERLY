package com.ledgerly.idempotency;

import java.io.Serializable;
import java.time.Instant;
import java.util.Objects;
import java.util.UUID;

import org.springframework.data.domain.Persistable;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.IdClass;
import jakarta.persistence.PostLoad;
import jakarta.persistence.PostPersist;
import jakarta.persistence.Table;
import jakarta.persistence.Transient;

/**
 * One row of "idempotency_keys": "this user's request with this key already created that transfer".
 *
 * Since V5 the id has TWO parts, (user_id, idempotency_key): keys are unique per user,
 * so my "abc123" and your "abc123" are different keys.
 *
 * Why Persistable: the id is set by us, not generated. Without this, Spring's save()
 * would see a non-null id, assume the row already exists and try to UPDATE/merge it.
 * With isNew() = true, save() always does a plain INSERT, so a duplicate key FAILS as it should.
 */
@Entity
@Table(name = "idempotency_keys")
@IdClass(IdempotencyKey.Id.class)
public class IdempotencyKey implements Persistable<IdempotencyKey.Id> {

	@jakarta.persistence.Id
	@Column(name = "user_id")
	private UUID userId;

	@jakarta.persistence.Id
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

	public IdempotencyKey(UUID userId, String key, String requestHash, UUID transferId) {
		this.userId = userId;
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
	public Id getId() {
		return new Id(userId, key);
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

	/** The two-part id. Field names must match the two @Id fields above. */
	public static class Id implements Serializable {

		private UUID userId;
		private String key;

		protected Id() {
		}

		public Id(UUID userId, String key) {
			this.userId = userId;
			this.key = key;
		}

		@Override
		public boolean equals(Object o) {
			return o instanceof Id other && Objects.equals(userId, other.userId) && Objects.equals(key, other.key);
		}

		@Override
		public int hashCode() {
			return Objects.hash(userId, key);
		}
	}
}
