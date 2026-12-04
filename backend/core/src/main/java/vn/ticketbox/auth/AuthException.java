package vn.ticketbox.auth;

import org.springframework.http.HttpStatus;
import vn.ticketbox.platform.error.BusinessException;

public final class AuthException extends BusinessException {
    private final int retryAfter;

    private AuthException(HttpStatus status, String code, String message, int retryAfter) {
        super(status, code, message);
        this.retryAfter = retryAfter;
    }

    @Override
    public int retryAfterSeconds() {
        return retryAfter;
    }

    public static AuthException invalidRequest() {
        return new AuthException(
                HttpStatus.BAD_REQUEST, "http_400", "Invalid email or idempotency key.", 0);
    }

    public static AuthException invalidOtp() {
        return new AuthException(HttpStatus.UNAUTHORIZED, "otp_invalid", "Incorrect code.", 0);
    }

    public static AuthException expiredOtp() {
        return new AuthException(HttpStatus.UNAUTHORIZED, "otp_expired", "No active code.", 0);
    }

    public static AuthException locked(int seconds) {
        return new AuthException(
                HttpStatus.TOO_MANY_REQUESTS, "otp_locked", "Too many code attempts.", seconds);
    }

    public static AuthException cooldown(int seconds) {
        return new AuthException(
                HttpStatus.TOO_MANY_REQUESTS,
                "otp_cooldown",
                "Wait before requesting a new code.",
                seconds);
    }

    static AuthException invalidRefresh() {
        return new AuthException(
                HttpStatus.UNAUTHORIZED, "refresh_invalid", "Invalid refresh token.", 0);
    }
}
