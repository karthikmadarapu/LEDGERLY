package com.ledgerly.transfer;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.HexFormat;
import java.util.UUID;

/**
 * "Move this much money from here to there." Already validated by the controller.
 */
public record TransferCommand(UUID fromAccountId, UUID toAccountId, long amount, String currency) {

	/**
	 * A fingerprint of the request, stored with the idempotency key.
	 * Same request -> same hash. Change any field (e.g. 500 -> 900) -> different hash.
	 */
	public String requestHash() {
		String canonical = fromAccountId + "|" + toAccountId + "|" + amount + "|" + currency;
		try {
			byte[] digest = MessageDigest.getInstance("SHA-256").digest(canonical.getBytes(StandardCharsets.UTF_8));
			return HexFormat.of().formatHex(digest);
		}
		catch (NoSuchAlgorithmException e) {
			throw new IllegalStateException("SHA-256 is always available in Java", e);
		}
	}
}
