package vn.ticketbox.platform.id;

import java.security.SecureRandom;
import java.util.UUID;

public final class UuidV7 {
    private static final SecureRandom RANDOM = new SecureRandom();

    private UuidV7() {}

    public static UUID next() {
        long high = (System.currentTimeMillis() << 16) | 0x7000L | RANDOM.nextInt(4096);
        long low = (RANDOM.nextLong() & 0x3fffffffffffffffL) | Long.MIN_VALUE;
        return new UUID(high, low);
    }
}
