package vn.ticketbox.auth.internal;

import java.nio.charset.StandardCharsets;
import java.security.GeneralSecurityException;
import java.security.MessageDigest;
import java.security.SecureRandom;
import java.util.Base64;
import java.util.HexFormat;
import java.util.List;
import java.util.UUID;
import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.core.io.ClassPathResource;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.data.redis.core.script.RedisScript;
import org.springframework.stereotype.Component;
import vn.ticketbox.auth.AuthException;

@Component
public class OtpStore {
    private static final SecureRandom RANDOM = new SecureRandom();
    private static final RedisScript<Long> REQUEST =
            RedisScript.of(new ClassPathResource("auth/otp-request.lua"), Long.class);
    private static final RedisScript<Long> VERIFY =
            RedisScript.of(new ClassPathResource("auth/otp-verify.lua"), Long.class);

    private final StringRedisTemplate redis;
    private final SecretKeySpec key;

    public OtpStore(
            StringRedisTemplate redis, @Value("${ticketbox.auth.otp-secret}") String secret) {
        this.redis = redis;
        byte[] decoded = Base64.getDecoder().decode(secret);
        if (decoded.length < 32) {
            throw new IllegalArgumentException("OTP HMAC key must be at least 32 bytes");
        }
        key = new SecretKeySpec(decoded, "HmacSHA256");
    }

    static String newCode() {
        return String.format(java.util.Locale.ROOT, "%06d", RANDOM.nextInt(1_000_000));
    }

    public String request(String email) {
        String prefix = prefix(email);
        String code = newCode();
        String generation = UUID.randomUUID().toString();
        String challenge =
                generation + ":" + digest("otp:" + email + ":" + generation + ":" + code);
        long result =
                redis.execute(
                        REQUEST,
                        List.of(prefix + ":otp", prefix + ":cooldown", prefix + ":lock"),
                        challenge,
                        "300",
                        "60");
        if (result < 0) {
            throw AuthException.locked(Math.toIntExact(-result));
        }
        if (result > 0) {
            throw AuthException.cooldown(Math.toIntExact(result));
        }
        return code;
    }

    public void verify(String email, String code) {
        String prefix = prefix(email);
        String otpKey = prefix + ":otp";
        // Redis applies the verdict only if the challenge that was checked is still current.
        for (int attempt = 0; attempt < 3; attempt++) {
            String challenge = (String) redis.opsForHash().get(otpKey, "challenge");
            boolean matches = false;
            if (challenge != null) {
                String generation = challenge.substring(0, 36);
                String expected = digest("otp:" + email + ":" + generation + ":" + code);
                matches =
                        MessageDigest.isEqual(
                                challenge.substring(37).getBytes(StandardCharsets.US_ASCII),
                                expected.getBytes(StandardCharsets.US_ASCII));
            }
            long result =
                    redis.execute(
                            VERIFY,
                            List.of(otpKey, prefix + ":lock"),
                            challenge == null ? "" : challenge,
                            matches ? "1" : "0",
                            "5",
                            "900");
            if (result == 0) {
                return;
            }
            if (result > 0) {
                throw AuthException.locked(Math.toIntExact(result));
            }
            if (result == -1) {
                throw AuthException.expiredOtp();
            }
            if (result == -3) {
                throw AuthException.invalidOtp();
            }
        }
        throw AuthException.invalidOtp();
    }

    private String prefix(String email) {
        return "auth:{" + digest("email:" + email) + "}";
    }

    private String digest(String input) {
        try {
            var mac = Mac.getInstance(key.getAlgorithm());
            mac.init(key);
            return HexFormat.of().formatHex(mac.doFinal(input.getBytes(StandardCharsets.UTF_8)));
        } catch (GeneralSecurityException e) {
            throw new IllegalStateException("Cannot compute OTP HMAC", e);
        }
    }
}
