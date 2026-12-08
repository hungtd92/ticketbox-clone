package vn.ticketbox.ticketing.internal;

import java.security.SecureRandom;

final class TicketCode {
    private static final String ALPHABET = "23456789ABCDEFGHJKLMNPQRSTUVWXYZ";
    private static final SecureRandom RANDOM = new SecureRandom();

    private TicketCode() {}

    static String next() {
        var code = new StringBuilder("TBX");
        for (int group = 0; group < 3; group++) {
            code.append('-');
            for (int character = 0; character < 4; character++) {
                code.append(ALPHABET.charAt(RANDOM.nextInt(ALPHABET.length())));
            }
        }
        return code.toString();
    }
}
