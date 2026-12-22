package com.pranav.aicodereviewer;

import org.junit.jupiter.api.Test;

import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;
import java.nio.charset.StandardCharsets;
import java.util.HexFormat;

import static org.assertj.core.api.Assertions.assertThat;

class SignatureVerifierTest {

    private static final String SECRET = "my-webhook-secret";
    private final SignatureVerifier verifier = new SignatureVerifier(SECRET);

    @Test
    void returnsTrueForValidSignature() throws Exception {
        byte[] payload = "{\"action\":\"opened\"}".getBytes(StandardCharsets.UTF_8);
        String signature = sign(payload, SECRET);

        assertThat(verifier.isValid(payload, signature)).isTrue();
    }

    @Test
    void returnsFalseForInvalidSignature() {
        byte[] payload = "{\"action\":\"opened\"}".getBytes(StandardCharsets.UTF_8);

        assertThat(verifier.isValid(payload, "sha256=0000000000000000000000000000000000000000000000000000000000000000"))
                .isFalse();
    }

    @Test
    void returnsFalseForMissingHeader() {
        byte[] payload = "{\"action\":\"opened\"}".getBytes(StandardCharsets.UTF_8);

        assertThat(verifier.isValid(payload, null)).isFalse();
        assertThat(verifier.isValid(payload, "")).isFalse();
    }

    static String sign(byte[] payload, String secret) throws Exception {
        Mac mac = Mac.getInstance("HmacSHA256");
        mac.init(new SecretKeySpec(secret.getBytes(StandardCharsets.UTF_8), "HmacSHA256"));
        return "sha256=" + HexFormat.of().formatHex(mac.doFinal(payload));
    }
}
