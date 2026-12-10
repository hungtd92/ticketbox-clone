package vn.ticketbox.platform.ratelimit;

final class FakeTurnstileVerifier implements TurnstileVerifier {
    @Override
    public boolean verify(String token) {
        return "dev-pass".equals(token);
    }
}
