package app.krista.extensions.dev_sec_ops.code_review.bitbucket_reviewer.engine.security;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.util.Locale;

import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;

/**
 * Verifies Bitbucket's {@code X-Hub-Signature: sha256=<hex>} header over the RAW request body.
 *
 * The comparison is constant-time: a byte-by-byte {@code equals} on the hex string would leak the
 * expected digest one character at a time to anyone able to time the endpoint.
 */
public final class WebhookSignatureVerifier {

    private static final String HMAC_SHA256 = "HmacSHA256";
    private static final String PREFIX = "sha256=";

    private final byte[] secret;

    public WebhookSignatureVerifier(String secret) {

        if (secret == null || secret.isBlank()) {

            throw new IllegalArgumentException("Webhook Secret is required to verify inbound deliveries.");
        }
        this.secret = secret.getBytes(StandardCharsets.UTF_8);
    }

    public boolean isValid(String signatureHeader, byte[] rawBody) {

        if (signatureHeader == null || signatureHeader.isBlank() || rawBody == null) {

            return false;
        }
        String presented = signatureHeader.trim();
        if (!presented.toLowerCase(Locale.ROOT).startsWith(PREFIX)) {

            return false;
        }
        byte[] expected = hexToBytes(computeHex(rawBody));
        byte[] actual = hexToBytes(presented.substring(PREFIX.length()));
        if (expected.length == 0 || actual.length == 0) {

            return false;
        }
        return MessageDigest.isEqual(expected, actual);
    }

    /** The signature value this verifier expects, used by the tests to sign their own fixtures. */
    public String sign(byte[] rawBody) {

        return PREFIX + computeHex(rawBody);
    }

    private String computeHex(byte[] rawBody) {

        try {

            Mac mac = Mac.getInstance(HMAC_SHA256);
            mac.init(new SecretKeySpec(secret, HMAC_SHA256));
            byte[] digest = mac.doFinal(rawBody);
            StringBuilder hex = new StringBuilder(digest.length * 2);
            for (byte b : digest) {

                hex.append(Character.forDigit((b >> 4) & 0xF, 16));
                hex.append(Character.forDigit(b & 0xF, 16));
            }
            return hex.toString();
        }
        catch (java.security.NoSuchAlgorithmException | java.security.InvalidKeyException cause) {

            throw new IllegalStateException("HMAC-SHA256 is unavailable or the secret is unusable", cause);
        }
    }

    private static byte[] hexToBytes(String hex) {

        String cleaned = hex == null ? "" : hex.trim();
        if (cleaned.isEmpty() || cleaned.length() % 2 != 0) {

            return new byte[0];
        }
        byte[] out = new byte[cleaned.length() / 2];
        for (int i = 0; i < out.length; i++) {

            int high = Character.digit(cleaned.charAt(i * 2), 16);
            int low = Character.digit(cleaned.charAt(i * 2 + 1), 16);
            if (high < 0 || low < 0) {

                return new byte[0];
            }
            out[i] = (byte) ((high << 4) | low);
        }
        return out;
    }
}
