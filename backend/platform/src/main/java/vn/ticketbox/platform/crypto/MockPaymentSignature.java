package vn.ticketbox.platform.crypto;

import java.nio.charset.StandardCharsets;
import java.security.GeneralSecurityException;
import java.security.MessageDigest;
import java.util.HexFormat;
import java.util.UUID;
import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;

public final class MockPaymentSignature {
    private final String secret;

    public MockPaymentSignature(String secret) {
        this.secret = secret;
    }

    public String sign(String prefix, byte[] body) {
        if (secret.isBlank()) {
            throw new IllegalStateException("MOCK_PAYMENT_SECRET is required.");
        }
        try {
            var mac = Mac.getInstance("HmacSHA256");
            mac.init(new SecretKeySpec(secret.getBytes(StandardCharsets.UTF_8), "HmacSHA256"));
            mac.update(prefix.getBytes(StandardCharsets.UTF_8));
            return HexFormat.of().formatHex(mac.doFinal(body));
        } catch (GeneralSecurityException failure) {
            throw new IllegalStateException("Could not sign mock payment.", failure);
        }
    }

    public boolean matches(String signature, String prefix, byte[] body) {
        if (secret.isBlank() || signature == null || signature.length() != 64) {
            return false;
        }
        try {
            return MessageDigest.isEqual(
                    HexFormat.of().parseHex(sign(prefix, body)),
                    HexFormat.of().parseHex(signature));
        } catch (IllegalArgumentException invalidHex) {
            return false;
        }
    }

    public static String checkout(UUID orderId, long amount, String returnUrl, long expires) {
        return orderId + "|" + amount + "|" + returnUrl + "|" + expires;
    }
}
