package vn.ticketbox.platform.ratelimit;

import java.time.Duration;
import java.util.List;
import org.springframework.boot.context.properties.ConfigurationProperties;

@ConfigurationProperties("ticketbox.ratelimit")
record RateLimitProperties(
        List<String> trustedProxies,
        int otpRequestIp,
        int otpVerifyIp,
        int queueJoinIp,
        int queueJoinUser,
        int queueStatusIp,
        int queueStatusUser,
        int holdsUser,
        int ordersUser,
        int defaultIp) {

    record Rule(String name, int capacity, Duration period) {
        Rule {
            if (capacity <= 0 || period.toMillis() <= 0) {
                throw new IllegalArgumentException("Invalid rate limit for " + name);
            }
        }
    }
}
