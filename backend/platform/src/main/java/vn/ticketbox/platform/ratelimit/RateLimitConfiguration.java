package vn.ticketbox.platform.ratelimit;

import com.fasterxml.jackson.databind.ObjectMapper;
import io.micrometer.core.instrument.MeterRegistry;
import java.net.URI;
import java.time.Duration;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.core.env.Environment;
import org.springframework.core.env.Profiles;
import org.springframework.data.redis.connection.RedisConnectionFactory;
import vn.ticketbox.platform.observability.MetricNames;

@Configuration(proxyBeanMethods = false)
@EnableConfigurationProperties(RateLimitProperties.class)
class RateLimitConfiguration {
    @Bean
    TurnstileVerifier turnstileVerifier(Environment env, MeterRegistry metrics, ObjectMapper json) {
        String mode = env.getProperty("ticketbox.turnstile.mode", "");
        if (mode.isBlank()
                && !env.acceptsProfiles(Profiles.of("prod"))
                && env.acceptsProfiles(Profiles.of("dev", "test"))) {
            mode = "fake";
        }
        return switch (mode) {
            case "fake" -> new FakeTurnstileVerifier();
            case "cloudflare" -> {
                String secret = env.getProperty("TURNSTILE_SECRET", "");
                if (secret.isBlank())
                    throw new IllegalStateException("TURNSTILE_SECRET is required");
                yield new CloudflareTurnstileVerifier(
                        secret,
                        metrics.counter("turnstile_unavailable_total"),
                        metrics.counter(MetricNames.TURNSTILE_UNAVAILABLE),
                        json,
                        URI.create("https://challenges.cloudflare.com/turnstile/v0/siteverify"),
                        Duration.ofSeconds(2));
            }
            default ->
                    throw new IllegalStateException(
                            "Configure ticketbox.turnstile.mode as cloudflare or fake");
        };
    }

    @Bean
    RequestProtection requestProtection(
            RateLimitProperties properties,
            RedisConnectionFactory redis,
            MeterRegistry metrics,
            TurnstileVerifier turnstile,
            ObjectMapper json) {
        return new RequestProtection(
                properties,
                new RedisRateLimiter(
                        redis,
                        metrics.counter("ratelimit_failopen_total"),
                        metrics.counter(MetricNames.RATE_LIMIT_FAILOPEN)),
                turnstile,
                json,
                metrics);
    }
}
