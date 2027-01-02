package com.ledgerly.transfer;

import java.net.URI;
import java.time.Instant;
import java.util.UUID;

import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import com.ledgerly.idempotency.IdempotentTransferService;
import com.ledgerly.user.LedgerlyUser;

import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Positive;
import jakarta.validation.constraints.Size;

/**
 * POST /api/transfers   (header: Idempotency-Key)   move money from MY account, at most once per key
 * GET  /api/transfers/{id}                          read a transfer I'm part of (ADMIN: any)
 * Both need a login; "me" comes from Spring Security, never from the body.
 */
@RestController
@RequestMapping("/api/transfers")
public class TransferController {

	public record TransferRequest(
			@NotNull UUID fromAccountId,
			@NotNull UUID toAccountId,
			@NotNull @Positive Long amount, // cents: 500 = $5.00
			@NotBlank @Pattern(regexp = "[A-Z]{3}", message = "must be a 3-letter ISO code like CAD") String currency) {

		TransferCommand toCommand() {
			return new TransferCommand(fromAccountId, toAccountId, amount, currency);
		}
	}

	public record TransferResponse(UUID id, UUID fromAccountId, UUID toAccountId, long amount, String currency,
			Instant createdAt) {
		static TransferResponse from(Transfer t) {
			return new TransferResponse(t.getId(), t.getFromAccountId(), t.getToAccountId(), t.getAmount(),
					t.getCurrency(), t.getCreatedAt());
		}
	}

	private final IdempotentTransferService idempotentTransfers;
	private final TransferService transfers;

	public TransferController(IdempotentTransferService idempotentTransfers, TransferService transfers) {
		this.idempotentTransfers = idempotentTransfers;
		this.transfers = transfers;
	}

	@PostMapping
	public ResponseEntity<TransferResponse> create(
			@AuthenticationPrincipal LedgerlyUser me,
			@RequestHeader("Idempotency-Key") @NotBlank @Size(max = 255) String idempotencyKey,
			@Valid @RequestBody TransferRequest request) {
		var result = idempotentTransfers.transfer(me, idempotencyKey, request.toCommand());
		Transfer t = result.transfer();
		return ResponseEntity
				.created(URI.create("/api/transfers/" + t.getId()))
				// Tells the client "this is the saved answer from your earlier identical request".
				.header("Idempotent-Replayed", String.valueOf(result.replayed()))
				.body(TransferResponse.from(t));
	}

	@GetMapping("/{id}")
	public TransferResponse get(@AuthenticationPrincipal LedgerlyUser me, @PathVariable UUID id) {
		return TransferResponse.from(transfers.getVisibleTo(me, id));
	}
}
