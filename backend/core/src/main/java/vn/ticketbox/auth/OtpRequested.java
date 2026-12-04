package vn.ticketbox.auth;

public record OtpRequested(String email, String code) {
    @Override
    public String toString() {
        return "OtpRequested";
    }
}
