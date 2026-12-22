package com.pranav.aicodereviewer;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;
import java.nio.charset.StandardCharsets;
import java.security.InvalidKeyException;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.HexFormat;

/**
 * Verifies GitHub webhook HMAC-SHA256 signatures against raw request bytes.
 */
@Component
public class SignatureVerifier {

    private static final String HMAC_SHA256 = "HmacSHA256";
    private static final String SIGNATURE_PREFIX = "sha256=";

    private final String secret;

    public SignatureVerifier(@Value("${github.webhook.secret:}") String secret) {
        this.secret = secret;
    }

    /**
     * Validates the {@code X-Hub-Signature-256} header against the raw payload bytes.
     *
     * @param payload         raw request body bytes
     * @param signatureHeader value of the {@code X-Hub-Signature-256} header
     * @return {@code true} if the signature is present and matches; {@code false} otherwise
     */
    public boolean isValid(byte[] payload, String signatureHeader) {
        if (secret == null || secret.isBlank()
                || payload == null
                || signatureHeader == null
                || !signatureHeader.startsWith(SIGNATURE_PREFIX)) {
            return false;
        }

        byte[] expectedDigest = computeHmacSha256(payload);
        String expectedHeader = SIGNATURE_PREFIX + HexFormat.of().formatHex(expectedDigest);

        return MessageDigest.isEqual(
                expectedHeader.getBytes(StandardCharsets.UTF_8),
                signatureHeader.getBytes(StandardCharsets.UTF_8)
        );
    }

    private byte[] computeHmacSha256(byte[] payload) {
        try {
            Mac mac = Mac.getInstance(HMAC_SHA256);
            SecretKeySpec keySpec = new SecretKeySpec(secret.getBytes(StandardCharsets.UTF_8), HMAC_SHA256);
            mac.init(keySpec);
            return mac.doFinal(payload);
        } catch (NoSuchAlgorithmException | InvalidKeyException e) {
            throw new IllegalStateException("Failed to compute HMAC-SHA256 signature", e);
        }
    }
}
