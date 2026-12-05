package com.healthcare.common.crypto;

import com.healthcare.common.exception.ServiceUnavailableException;
import com.healthcare.common.util.Hashing;
import com.healthcare.config.AppProperties;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Component;

import javax.crypto.Cipher;
import javax.crypto.spec.GCMParameterSpec;
import javax.crypto.spec.SecretKeySpec;
import java.nio.ByteBuffer;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.SecureRandom;
import java.util.Base64;

/**
 * AES-256-GCM encryption for sensitive identifiers stored in PostgreSQL (insurance
 * policy and member numbers). The key comes from {@code APP_DATA_ENCRYPTION_KEY}
 * (base64, 32 bytes) and is never stored with the data. Without a key, writes that need
 * encryption are refused with 503 rather than stored in plaintext.
 */
@Slf4j
@Component
public class FieldCipher {

    private static final String PREFIX = "v1:";
    private static final SecureRandom RANDOM = new SecureRandom();

    private final byte[] key;
    private final byte[] hashKey;

    public FieldCipher(AppProperties properties) {
        byte[] decoded = null;
        String raw = properties.getCrypto().getDataKey();
        if (raw != null && !raw.isBlank()) {
            try {
                decoded = Base64.getDecoder().decode(raw.trim());
            } catch (IllegalArgumentException e) {
                decoded = null;
            }
            if (decoded == null || decoded.length != 32) {
                throw new IllegalStateException("app.crypto.data-key must be base64 for exactly 32 bytes");
            }
        } else {
            log.warn("APP_DATA_ENCRYPTION_KEY is not set; storing insurance identifiers is disabled");
        }
        this.key = decoded;
        this.hashKey = decoded == null ? null : sha256(("hash-key:" + Base64.getEncoder().encodeToString(decoded))
                .getBytes(StandardCharsets.UTF_8));
    }

    public boolean available() {
        return key != null;
    }

    public String encrypt(String plaintext) {
        requireKey();
        try {
            byte[] iv = new byte[12];
            RANDOM.nextBytes(iv);
            Cipher cipher = Cipher.getInstance("AES/GCM/NoPadding");
            cipher.init(Cipher.ENCRYPT_MODE, new SecretKeySpec(key, "AES"), new GCMParameterSpec(128, iv));
            byte[] ct = cipher.doFinal(plaintext.getBytes(StandardCharsets.UTF_8));
            return PREFIX + Base64.getEncoder().encodeToString(ByteBuffer.allocate(iv.length + ct.length).put(iv).put(ct).array());
        } catch (Exception e) {
            throw new IllegalStateException("Encryption failed");
        }
    }

    public String decrypt(String stored) {
        if (stored == null || !stored.startsWith(PREFIX)) {
            return stored; // legacy plaintext row
        }
        requireKey();
        try {
            byte[] all = Base64.getDecoder().decode(stored.substring(PREFIX.length()));
            Cipher cipher = Cipher.getInstance("AES/GCM/NoPadding");
            cipher.init(Cipher.DECRYPT_MODE, new SecretKeySpec(key, "AES"), new GCMParameterSpec(128, all, 0, 12));
            return new String(cipher.doFinal(all, 12, all.length - 12), StandardCharsets.UTF_8);
        } catch (Exception e) {
            throw new ServiceUnavailableException("DECRYPTION_FAILED", "Stored identifiers could not be read");
        }
    }

    /** Keyed, deterministic hash for uniqueness checks without storing plaintext. */
    public String blindIndex(String normalized) {
        requireKey();
        return Hashing.hmacSha256Hex(hashKey, normalized);
    }

    private void requireKey() {
        if (key == null) {
            throw new ServiceUnavailableException("ENCRYPTION_NOT_CONFIGURED",
                    "Secure storage for insurance identifiers is not configured on this server");
        }
    }

    private static byte[] sha256(byte[] value) {
        try {
            return MessageDigest.getInstance("SHA-256").digest(value);
        } catch (Exception e) {
            throw new IllegalStateException(e);
        }
    }
}
