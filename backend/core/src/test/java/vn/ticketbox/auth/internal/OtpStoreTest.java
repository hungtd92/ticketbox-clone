package vn.ticketbox.auth.internal;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyList;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.RETURNS_DEEP_STUBS;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import java.util.Base64;
import java.util.stream.IntStream;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentMatchers;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.data.redis.core.script.RedisScript;
import vn.ticketbox.auth.AuthException;

class OtpStoreTest {
    private static final String EMAIL = "buyer@vehub.local";
    private final StringRedisTemplate redis = mock(StringRedisTemplate.class, RETURNS_DEEP_STUBS);
    private final OtpStore store =
            new OtpStore(redis, Base64.getEncoder().encodeToString(new byte[32]));

    @Test
    void generatesSixAsciiDigits() {
        var codes = IntStream.range(0, 128).mapToObj(ignored -> OtpStore.newCode()).toList();
        assertThat(codes).allMatch(code -> code.matches("[0-9]{6}"));
    }

    @Test
    void surfacesRemainingCooldownSeconds() {
        when(redis.execute(
                        ArgumentMatchers.<RedisScript<Long>>any(),
                        anyList(),
                        any(),
                        eq("300"),
                        eq("60")))
                .thenReturn(37L);
        assertThatThrownBy(() -> store.request(EMAIL))
                .isInstanceOfSatisfying(
                        AuthException.class,
                        e -> {
                            assertThat(e.code()).isEqualTo("otp_cooldown");
                            assertThat(e.retryAfterSeconds()).isEqualTo(37);
                        });
    }

    @Test
    void mapsFourWrongAttemptsAndTheFifthLock() {
        String challenge = "test:" + "0".repeat(64);
        when(redis.opsForHash().get(anyString(), eq("challenge"))).thenReturn(challenge);
        when(redis.execute(
                        ArgumentMatchers.<RedisScript<Long>>any(),
                        anyList(),
                        eq(challenge),
                        eq("0"),
                        eq("5"),
                        eq("900")))
                .thenReturn(-3L, -3L, -3L, -3L, 900L);
        for (int failure = 0; failure < 4; failure++) {
            assertThatThrownBy(() -> store.verify(EMAIL, "123456"))
                    .isInstanceOfSatisfying(
                            AuthException.class,
                            e -> assertThat(e.code()).isEqualTo("otp_invalid"));
        }
        assertThatThrownBy(() -> store.verify(EMAIL, "123456"))
                .isInstanceOfSatisfying(
                        AuthException.class,
                        e -> {
                            assertThat(e.code()).isEqualTo("otp_locked");
                            assertThat(e.retryAfterSeconds()).isEqualTo(900);
                        });
    }
}
