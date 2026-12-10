package vn.ticketbox.platform.ratelimit;

import io.github.bucket4j.BucketConfiguration;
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

    record Rule(String name, BucketConfiguration configuration) {
        Rule(String name, int capacity, Duration period) {
            this(
                    name,
                    BucketConfiguration.builder()
                            .addLimit(
                                    limit ->
                                            limit.capacity(capacity).refillGreedy(capacity, period))
                            .build());
        }
    }
}
