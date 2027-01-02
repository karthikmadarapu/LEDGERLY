package com.ledgerly.idempotency;

import org.springframework.data.jpa.repository.JpaRepository;

/** The id is the two-part key (user_id, idempotency_key). */
public interface IdempotencyKeyRepository extends JpaRepository<IdempotencyKey, IdempotencyKey.Id> {
}
