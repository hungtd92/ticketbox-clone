package vn.ticketbox.auth;

import java.time.Duration;
import java.util.UUID;
import org.springframework.http.HttpHeaders;
import org.springframework.http.ResponseCookie;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.web.bind.annotation.RestController;
import vn.ticketbox.api.ApiApi;
import vn.ticketbox.api.model.AuthSession;
import vn.ticketbox.api.model.AuthUser;
import vn.ticketbox.api.model.OtpAccepted;
import vn.ticketbox.api.model.OtpRequest;
import vn.ticketbox.api.model.OtpVerify;

@RestController
class OtpController implements ApiApi {
    private final AuthService auth;

    OtpController(AuthService auth) {
        this.auth = auth;
    }

    @Override
    public ResponseEntity<OtpAccepted> requestOtp(
            String turnstileToken, String idempotencyKey, OtpRequest request) {
        validateKey(idempotencyKey);
        auth.request(request.getEmail());
        return ResponseEntity.accepted().body(new OtpAccepted("OTP request accepted."));
    }

    @Override
    public ResponseEntity<AuthSession> verifyOtp(String idempotencyKey, OtpVerify request) {
        validateKey(idempotencyKey);
        return withSession(auth.verify(request.getEmail(), request.getCode()));
    }

    @Override
    public ResponseEntity<AuthSession> refreshSession(String idempotencyKey, String refresh) {
        validateKey(idempotencyKey);
        return withSession(auth.refresh(refresh));
    }

    @Override
    public ResponseEntity<Void> logout(String idempotencyKey, String refresh) {
        validateKey(idempotencyKey);
        auth.logout(refresh);
        return ResponseEntity.noContent()
                .header(HttpHeaders.SET_COOKIE, cookie("", Duration.ZERO))
                .build();
    }

    @Override
    public ResponseEntity<AuthUser> getMe() {
        String subject = SecurityContextHolder.getContext().getAuthentication().getName();
        return ResponseEntity.ok(auth.user(UUID.fromString(subject)));
    }

    private static void validateKey(String key) {
        if (key.isBlank() || key.length() > 128) {
            throw AuthException.invalidRequest();
        }
    }

    private static ResponseEntity<AuthSession> withSession(AuthService.Session session) {
        return ResponseEntity.ok()
                .header(HttpHeaders.SET_COOKIE, cookie(session.refresh(), AuthService.REFRESH_TTL))
                .body(session.body());
    }

    private static String cookie(String value, Duration age) {
        return ResponseCookie.from("refreshToken", value)
                .httpOnly(true)
                .secure(true)
                .sameSite("Lax")
                .path("/api/v1/auth")
                .maxAge(age)
                .build()
                .toString();
    }
}
