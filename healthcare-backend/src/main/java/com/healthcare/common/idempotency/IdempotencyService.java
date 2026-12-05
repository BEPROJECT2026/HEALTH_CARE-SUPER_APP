package com.healthcare.common.idempotency;

import com.healthcare.common.exception.BadRequestException;
import com.healthcare.common.exception.ConflictException;
import com.healthcare.common.util.Hashing;
import lombok.RequiredArgsConstructor;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.function.LongSupplier;
import java.util.regex.Pattern;

/**
 * Per-account idempotency for retry-sensitive writes.
 *
 * <p>Runs inside the business transaction. The key row is inserted with
 * {@code ON CONFLICT DO NOTHING}; a concurrent request with the same key blocks on the
 * unique index until the first transaction finishes, then sees its committed row.
 * If the first transaction rolled back, the key is free again. Exact replays return the
 * original resource; reuse of a key with a different payload is a 409.
 */
@Service
@RequiredArgsConstructor
public class IdempotencyService {

    private static final Pattern KEY_FORMAT = Pattern.compile("^[A-Za-z0-9._:-]{8,128}$");

    private final JdbcTemplate jdbcTemplate;

    public record Outcome(long resourceId, boolean replayed) {
    }

    /**
     * @param key         client key; when null the operation simply runs (no replay protection)
     * @param fingerprint canonical representation of the request payload
     * @param create      performs the write and returns the new resource ID
     */
    @Transactional(propagation = Propagation.MANDATORY)
    public Outcome execute(long userId, String scope, String key, String fingerprint, LongSupplier create) {
        if (key == null || key.isBlank()) {
            return new Outcome(create.getAsLong(), false);
        }
        String trimmed = key.trim();
        if (!KEY_FORMAT.matcher(trimmed).matches()) {
            throw new BadRequestException("VALIDATION_FAILED", "Invalid request payload",
                    Map.of("Idempotency-Key", "Use 8-128 letters, digits, '.', '_', ':' or '-'"));
        }
        String hash = Hashing.sha256Hex(fingerprint);
        int inserted = jdbcTemplate.update(
                "INSERT INTO idempotency_keys (user_id, scope, idem_key, request_hash, created_at) "
                        + "VALUES (?, ?, ?, ?, now()) ON CONFLICT (user_id, scope, idem_key) DO NOTHING",
                userId, scope, trimmed, hash);
        if (inserted == 1) {
            long id = create.getAsLong();
            jdbcTemplate.update("UPDATE idempotency_keys SET resource_id = ? WHERE user_id = ? AND scope = ? AND idem_key = ?",
                    id, userId, scope, trimmed);
            return new Outcome(id, false);
        }
        Existing existing = find(userId, scope, trimmed)
                .orElseThrow(() -> new ConflictException("IDEMPOTENCY_IN_PROGRESS",
                        "A request with this key is still being processed. Retry shortly"));
        if (!existing.requestHash().equals(hash)) {
            throw new ConflictException("IDEMPOTENCY_KEY_REUSED",
                    "This idempotency key was already used for a different request");
        }
        if (existing.resourceId() == null) {
            throw new ConflictException("IDEMPOTENCY_IN_PROGRESS",
                    "A request with this key is still being processed. Retry shortly");
        }
        return new Outcome(existing.resourceId(), true);
    }

    private Optional<Existing> find(long userId, String scope, String key) {
        List<Existing> rows = jdbcTemplate.query(
                "SELECT request_hash, resource_id FROM idempotency_keys WHERE user_id = ? AND scope = ? AND idem_key = ?",
                (rs, i) -> new Existing(rs.getString(1), (Long) rs.getObject(2)),
                userId, scope, key);
        return rows.stream().findFirst();
    }

    private record Existing(String requestHash, Long resourceId) {
    }
}
