package vn.ticketbox.platform.ratelimit;

public interface TurnstileVerifier {
    boolean verify(String token);
}
